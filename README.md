# PulseEye Music v2 (Android + Rust DSP)

## Yang baru di v2
- **Frekuensi stabil**: skala dB relatif puncak + auto-gain, hasil selalu 0..1 (tidak penuh terus). Gain diatur 1 slider (dB) + preset Rendah/Normal/Tinggi/Maks; tinggi bar & tinggi overlay bebas diatur (overlay hingga 600dp).
- **Tombol mengambang**: ketuk → ikon muncul melingkar mengelilingi tombol (bukan dropdown teks); tekan lama = putar/jeda; seret lalu menempel ke sisi layar.
- **Overlay keyboard/mouse**: tidak ada lagi tombol yang menyala sendiri saat muncul; semua tombol keyboard dipetakan; deteksi keyboard/mouse fisik; penjaga tombol nyangkut.
- **Izin**: layar izin saat pertama dibuka (audio, musik, notifikasi, overlay, aksesibilitas, baterai, semua file).
- **Pemutar**: audio focus, jeda saat headset dicabut, MediaSession (tombol headset & layar kunci), lagu rusak dilewati, perbaikan crash foreground service.


Pemutar musik Android full-screen (edge-to-edge) dengan **engine FFT berbasis Rust (`librust_dsp.so`)**, overlay frekuensi musik mengambang, tombol mata bulat mengambang dengan gerakan natural acak, dan virtualizer keyboard/mouse yang bisa diprogram lewat kode JSON di dalam aplikasi.

## Fitur Utama
- **Rust Native DSP Engine** (`rust_dsp/`): FFT radix-2 + Hann window + logarithmic band binning + exponential smoothing + bass detector via JNI (dengan fallback otomatis Kotlin jika perlu).
- **Frequency Overlay Mengambang**:
  - Snap magnetik **hanya ke tepi ATAS dan BAWAH** (tidak menempel kiri/kanan).
  - **Auto-rotasi 180°** ketika ditempelkan ke tepi atas.
  - Pegangan kiri/kanan untuk **menarik panjang/lebar UI**, lalu **simpan posisi**.
- **Tombol Mengambang Bulat (Eye Button)**:
  - Ring frekuensi musik mengelilingi tepi lingkaran.
  - Mata di tengah berkedip, melihat, dan melirik secara **acak/prosedural natural** (bukan animasi kaku) serta membesar halus saat beat bass muncul.
  - Menu cepat multi-fungsi: tampil/sembunyikan frekuensi, pindah atas/bawah, play/pause/next/prev, toggle virtualizer, buka aplikasi.
- **Virtualizer Keyboard & Mouse**:
  - Mode: *Keyboard saja*, *Mouse kursor saja*, atau *Keduanya* (bisa dipisah, digeser, diperlebar).
  - Preset Gaming (`WASD`), Compact, Macro, atau **Kode Kustom JSON** langsung dari editor kode di dalam aplikasi.
  - **Multi-select tombol** untuk mengatur visual awal (idle) dan visual klik (active).
- **Tema & Warna**: Dark Obsidian, Rainbow Neon, Cyberpunk, Aurora, Sunset, Pastel, Monochrome.
- **Multi-Bahasa**: Otomatis mengikuti bahasa sistem (Indonesia, Inggris, Spanyol, Jepang, Mandarin).
- **Scan Penyimpanan**: MediaStore + pemindaian folder fallback (`.mp3`, `.flac`, `.wav`, `.ogg`, `.m4a`, `.aac`, `.opus`).
- **Ikon Aplikasi**: Custom generated neon ring + eye icon terpasang di semua densitas `mipmap` & adaptive icon.

## Cara Upload & Build Otomatis (Termux -> GitHub Actions -> Release)

1. Ekstrak file zip proyek di Termux:
   ```bash
   unzip PulseEye-Music-Android-Rust.zip -d ~/PulseEyeMusic
   cd ~/PulseEyeMusic
   chmod +x upload_termux.sh
   ./upload_termux.sh
   ```
2. GitHub Actions otomatis:
   - Mengompilasi library native Rust `librust_dsp.so` (`arm64-v8a` & `armeabi-v7a`)
   - Membangun APK release bertanda tangan
   - Mempublikasikan rilis otomatis di `https://github.com/Scripting-404/Music/releases`
