use jni::objects::{JByteArray, JClass, JFloatArray};
use jni::sys::{jboolean, jfloat, jint};
use jni::JNIEnv;
use std::f32::consts::PI;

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

/// Converts raw Android Visualizer FFT byte pairs into smoothed logarithmic bands [0.0..1.0].
#[no_mangle]
pub extern "system" fn Java_com_scripting404_pulseeyemusic_audio_RustDspEngine_nativeProcessFft(
    mut env: JNIEnv,
    _class: JClass,
    fft_bytes: JByteArray,
    prev_bands: JFloatArray,
    out_bands: JFloatArray,
    sensitivity: jfloat,
    attack: jfloat,
    release: jfloat,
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
    if bins < 2 {
        return 0.0;
    }

    let mut mags = vec![0.0f32; bins];
    for i in 1..bins {
        let r = fft[2 * i] as f32;
        let im = fft[2 * i + 1] as f32;
        mags[i] = (r * r + im * im).sqrt() / 128.0;
    }

    let mut out = vec![0.0f32; num_bands];
    let mut bass_sum = 0.0f32;
    let bass_count = (num_bands / 5).max(1);
    let min_bin = 1.0f32;
    let max_bin = (bins - 1) as f32;

    for b in 0..num_bands {
        let t0 = b as f32 / num_bands as f32;
        let t1 = (b + 1) as f32 / num_bands as f32;
        let s = (min_bin * (max_bin / min_bin).powf(t0)).floor() as usize;
        let e = ((min_bin * (max_bin / min_bin).powf(t1)).ceil() as usize).max(s + 1).min(bins);

        let mut peak = 0.0f32;
        let mut avg = 0.0f32;
        let count = (e - s).max(1) as f32;
        for idx in s..e {
            let v = mags[idx];
            if v > peak {
                peak = v;
            }
            avg += v;
        }
        avg /= count;
        let raw = ((peak * 0.65 + avg * 0.35) * sensitivity * (1.0 + t0 * 0.65)).clamp(0.0, 1.0);
        let smooth = if raw > prev[b] {
            prev[b] + (raw - prev[b]) * attack.clamp(0.05, 1.0)
        } else {
            prev[b] + (raw - prev[b]) * release.clamp(0.02, 1.0)
        };
        out[b] = smooth.clamp(0.0, 1.0);
        if b < bass_count {
            bass_sum += out[b];
        }
    }

    let _ = env.set_float_array_region(&out_bands, 0, &out);
    (bass_sum / bass_count as f32).clamp(0.0, 1.0)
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
