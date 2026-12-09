# Catatan Perubahan

## 0.2
- Database lokal (Room): agen AI (model, peran, parameter), ruang diskusi, anggota agen per diskusi, pesan dengan status streaming, lampiran, dan aset buatan AI.
- Repositori untuk agen dan diskusi; pesan yang tertinggal berstatus streaming saat aplikasi tertutup paksa dapat ditandai gagal.
- Skema database diekspor agar migrasi ke depan aman dan percakapan pengguna tidak hilang.

## 0.1
- Fondasi proyek: Kotlin, Jetpack Compose (Material 3), Hilt, dan Navigation Compose, dengan layar awal Ruang Kerja dan Setelan.
- Antarmuka LlmProvider sebagai satu pintu untuk model cloud maupun lokal (diisi di tahap berikutnya).
- Pembaruan Aplikasi di Setelan: pilih jalur Stabil, Beta, atau Alpha, periksa versi terbaru, unduh, dan pasang.
- Build otomatis lewat GitHub Actions dengan rilis bertanda tangan, tiga jalur rilis, dan arsip permanen setiap build.
- Situs web dengan beranda, kebijakan privasi, ketentuan layanan, dan catatan perubahan.
