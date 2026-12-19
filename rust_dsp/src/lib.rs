use jni::objects::{JByteArray, JClass, JFloatArray};
use jni::sys::{jboolean, jfloat, jint};
use jni::JNIEnv;
use std::f32::consts::PI;
use std::sync::atomic::{AtomicU32, Ordering};

// Level referensi AGC (otomatis) dan frekuensi puncak terakhir, disimpan antar-frame.
static AGC_PEAK: AtomicU32 = AtomicU32::new(0);
static LAST_PEAK_HZ: AtomicU32 = AtomicU32::new(0);

#[inline]
fn load_f32(a: &AtomicU32) -> f32 {
    f32::from_bits(a.load(Ordering::Relaxed))
}

#[inline]
fn store_f32(a: &AtomicU32, v: f32) {
    a.store(v.to_bits(), Ordering::Relaxed);
}

/// Lantai referensi AGC: mencegah derau/hening diperbesar jadi bar penuh.
const AGC_MIN_REF: f32 = 6.0;
/// Referensi tetap saat auto-gain dimatikan (kira-kira level musik keras di Visualizer Android).
const FIXED_REF: f32 = 90.0;
/// Rentang dinamis yang ditampilkan (dB di bawah puncak).
const DB_RANGE: f32 = 50.0;
/// Headroom di atas puncak referensi (puncak lagu hanya mendekati penuh saat benar-benar keras).
const HEADROOM: f32 = 2.0;
/// Kurva tampilan: menekan bar tengah-bawah agar ada variasi tinggi-rendah.
const CURVE: f32 = 1.6;

#[inline]
fn fft_radix2(re: &mut [f32], im: &mut [f32]) {
    let n = re.len();
    if n <= 1 || (n & (n - 1)) != 0 {
        return;
    }
    // Bit-reversal permutation
    let mut j = 0usize;
    for i in 1..n {
        let mut bit = n >> 1;
        while j & bit != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j ^= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2usize;
    while len <= n {
        let ang = -2.0 * PI / (len as f32);
        let wlen_r = ang.cos();
        let wlen_i = ang.sin();
        let half = len >> 1;
        let mut i = 0usize;
        while i < n {
            let mut wr = 1.0f32;
            let mut wi = 0.0f32;
            for k in 0..half {
                let u_r = re[i + k];
                let u_i = im[i + k];
                let v_r = re[i + k + half] * wr - im[i + k + half] * wi;
                let v_i = re[i + k + half] * wi + im[i + k + half] * wr;
                re[i + k] = u_r + v_r;
                im[i + k] = u_i + v_i;
                re[i + k + half] = u_r - v_r;
                im[i + k + half] = u_i - v_i;
                let next_wr = wr * wlen_r - wi * wlen_i;
                wi = wr * wlen_i + wi * wlen_r;
                wr = next_wr;
            }
            i += len;
        }
        len <<= 1;
    }
}

fn next_pow2_le(n: usize) -> usize {
    let mut p = 1usize;
    while (p << 1) <= n {
        p <<= 1;
    }
    p
}

/// Mengubah data FFT mentah Android Visualizer menjadi pita logaritmik [0.0..1.0].
///
/// Perbaikan v2: skala dB relatif terhadap puncak (AGC), kompensasi tilt treble,
/// gain dalam dB (bukan pengali liar), dan hasil SELALU dibatasi 0..1 sehingga bar
/// tidak lagi "penuh terus".
#[no_mangle]
pub extern "system" fn Java_com_scripting404_pulseeyemusic_audio_RustDspEngine_nativeProcessFft(
    mut env: JNIEnv,
    _class: JClass,
    fft_bytes: JByteArray,
    prev_bands: JFloatArray,
    out_bands: JFloatArray,
    gain_linear: jfloat,
    attack: jfloat,
    release: jfloat,
    sample_rate_hz: jfloat,
    auto_gain: jboolean,
) -> jfloat {
    let fft = match env.convert_byte_array(fft_bytes) {
        Ok(v) => v,
        Err(_) => return 0.0,
    };
    let num_bands = match env.get_array_length(&out_bands) {
        Ok(n) if n > 0 => n as usize,
        _ => return 0.0,
    };

    let mut prev = vec![0.0f32; num_bands];
    let _ = env.get_float_array_region(&prev_bands, 0, &mut prev);

    let bins = fft.len() / 2;
    if bins < 4 {
        return 0.0;
    }

    let sr = if sample_rate_hz > 8000.0 { sample_rate_hz } else { 44100.0 };
    let nyquist = sr * 0.5;
    let hz_per_bin = sr / fft.len() as f32;

    // Magnitudo linear tiap bin (bin 0 berisi DC/Nyquist -> dilewati)
    let mut mags = vec![0.0f32; bins];
    for i in 1..bins {
        let r = fft[2 * i] as f32;
        let im = fft[2 * i + 1] as f32;
        mags[i] = (r * r + im * im).sqrt();
    }

    // Rentang frekuensi tampilan: 30 Hz .. min(16 kHz, ~Nyquist)
    let low_hz = 30.0f32;
    let high_hz = (nyquist * 0.95).min(16000.0).max(low_hz * 4.0);
    let ratio = high_hz / low_hz;

    let mut raw = vec![0.0f32; num_bands];
    let mut frame_max = 0.0f32;
    for b in 0..num_bands {
        let t0 = b as f32 / num_bands as f32;
        let t1 = (b + 1) as f32 / num_bands as f32;
        let f0 = low_hz * ratio.powf(t0);
        let f1 = low_hz * ratio.powf(t1);
        let s = ((f0 / hz_per_bin).floor() as usize).max(1).min(bins - 1);
        let e = ((f1 / hz_per_bin).ceil() as usize).max(s + 1).min(bins);

        let mut peak = 0.0f32;
        let mut sum = 0.0f32;
        for idx in s..e {
            let v = mags[idx];
            if v > peak {
                peak = v;
            }
            sum += v;
        }
        let avg = sum / (e - s).max(1) as f32;
        let v = peak * 0.6 + avg * 0.4;
        raw[b] = v;
        if v > frame_max {
            frame_max = v;
        }
    }

    // AGC: referensi naik cepat saat keras, turun perlahan saat pelan
    let mut ref_peak = load_f32(&AGC_PEAK);
    if auto_gain != 0 {
        if frame_max > ref_peak {
            ref_peak += (frame_max - ref_peak) * 0.30;
        } else {
            ref_peak *= 0.9975;
        }
        if ref_peak < AGC_MIN_REF {
            ref_peak = AGC_MIN_REF;
        }
        store_f32(&AGC_PEAK, ref_peak);
    } else {
        ref_peak = FIXED_REF;
    }

    let gain_db = 20.0 * gain_linear.clamp(0.05, 20.0).log10();
    let att = attack.clamp(0.05, 1.0);
    let rel = release.clamp(0.02, 1.0);

    let mut out = vec![0.0f32; num_bands];
    let mut bass_sum = 0.0f32;
    let bass_count = (num_bands / 5).max(1);
    let mut best_b = 0usize;
    let mut best_v = -1.0f32;

    for b in 0..num_bands {
        let t = (b as f32 + 0.5) / num_bands as f32;
        let norm = (raw[b] / (ref_peak * HEADROOM)).max(1e-5);
        // dB relatif puncak + kompensasi tilt (treble secara alami lebih lemah) + gain pengguna
        let db = 20.0 * norm.log10() + t * 4.0 + gain_db;
        let target = ((db + DB_RANGE) / DB_RANGE).clamp(0.0, 1.0).powf(CURVE);
        let smooth = if target > prev[b] {
            prev[b] + (target - prev[b]) * att
        } else {
            prev[b] + (target - prev[b]) * rel
        };
        let v = smooth.clamp(0.0, 1.0);
        out[b] = v;
        if v > best_v {
            best_v = v;
            best_b = b;
        }
        if b < bass_count {
            bass_sum += v;
        }
    }

    // Frekuensi puncak (tengah pita terkuat)
    let tc = (best_b as f32 + 0.5) / num_bands as f32;
    store_f32(&LAST_PEAK_HZ, if best_v > 0.05 { low_hz * ratio.powf(tc) } else { 0.0 });

    let _ = env.set_float_array_region(&out_bands, 0, &out);
    (bass_sum / bass_count as f32).clamp(0.0, 1.0)
}

/// Frekuensi puncak (Hz) dari frame terakhir yang diproses.
#[no_mangle]
pub extern "system" fn Java_com_scripting404_pulseeyemusic_audio_RustDspEngine_nativeLastPeakHz(
    _env: JNIEnv,
    _class: JClass,
) -> jfloat {
    load_f32(&LAST_PEAK_HZ)
}

/// Reset level AGC (dipanggil saat ganti lagu).
#[no_mangle]
pub extern "system" fn Java_com_scripting404_pulseeyemusic_audio_RustDspEngine_nativeResetAgc(
    _env: JNIEnv,
    _class: JClass,
) {
    store_f32(&AGC_PEAK, 0.0);
    store_f32(&LAST_PEAK_HZ, 0.0);
}

/// Optional PCM waveform -> Hann window -> Radix-2 FFT -> logarithmic bands.
#[no_mangle]
pub extern "system" fn Java_com_scripting404_pulseeyemusic_audio_RustDspEngine_nativeAnalyzeWaveform(
    mut env: JNIEnv,
    _class: JClass,
    wave_bytes: JByteArray,
    prev_bands: JFloatArray,
    out_bands: JFloatArray,
    sensitivity: jfloat,
    is_unsigned: jboolean,
) -> jint {
    let wave = match env.convert_byte_array(wave_bytes) {
        Ok(v) => v,
        Err(_) => return -1,
    };
    let num_bands = match env.get_array_length(&out_bands) {
        Ok(n) if n > 0 => n as usize,
        _ => return -1,
    };
    let n = next_pow2_le(wave.len()).min(1024);
    if n < 32 {
        return -1;
    }

    let mut re = vec![0.0f32; n];
    let mut im = vec![0.0f32; n];
    for i in 0..n {
        let sample = if is_unsigned != 0 {
            ((wave[i] as u8) as f32 - 128.0) / 128.0
        } else {
            wave[i] as f32 / 128.0
        };
        let hann = 0.5 * (1.0 - (2.0 * PI * i as f32 / (n as f32 - 1.0)).cos());
        re[i] = sample * hann;
    }

    fft_radix2(&mut re, &mut im);

    let mut prev = vec![0.0f32; num_bands];
    let _ = env.get_float_array_region(&prev_bands, 0, &mut prev);
    let mut out = vec![0.0f32; num_bands];
    let half = n / 2;
    for b in 0..num_bands {
        let t0 = b as f32 / num_bands as f32;
        let t1 = (b + 1) as f32 / num_bands as f32;
        let s = (1.0f32 * (half as f32).powf(t0)).floor() as usize;
        let e = ((1.0f32 * (half as f32).powf(t1)).ceil() as usize).max(s + 1).min(half);
        let mut sum = 0.0f32;
        for idx in s..e {
            sum += (re[idx] * re[idx] + im[idx] * im[idx]).sqrt() / (n as f32 * 0.25);
        }
        let val = ((sum / (e - s).max(1) as f32) * sensitivity).clamp(0.0, 1.0);
        out[b] = if val > prev[b] {
            prev[b] + (val - prev[b]) * 0.58
        } else {
            prev[b] + (val - prev[b]) * 0.20
        };
    }

    let _ = env.set_float_array_region(&out_bands, 0, &out);
    0
}
