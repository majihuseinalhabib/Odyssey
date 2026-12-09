# Catatan Perubahan

## 0.4
- Chat dengan satu AI: jawaban mengalir kata demi kata, tombol berhenti saat AI menulis, dan jawaban sebagian tetap tersimpan bila dihentikan.
- Layar Agen: buat, ubah, dan hapus agen (nama, penyedia, model, dan peran/system prompt). Agen yang kuncinya belum diisi diberi tanda.
- Daftar diskusi di layar utama: diskusi baru dengan memilih agen, judul otomatis dari pesan pertama, waktu terakhir, dan hapus diskusi.
- Jawaban yang gagal menampilkan penyebabnya dengan tombol Coba lagi; jawaban yang terputus karena aplikasi ditutup paksa ditandai gagal.
- Database naik ke versi 2 (kolom keterangan kesalahan) dengan migrasi, data lama tetap aman.

## 0.3
- Kunci API sendiri (BYOK) di Pengaturan untuk Google Gemini, OpenAI, Anthropic Claude, Groq, dan OpenRouter: simpan, ganti, hapus, atur model bawaan, dan uji koneksi per penyedia.
- Kunci disimpan terenkripsi (AES-GCM, kunci enkripsi di Android Keystore) dan tidak ikut cadangan.
- Lapisan jaringan dengan respons streaming untuk semua penyedia, pembatalan yang memutus sambungan, dan pesan kesalahan berbahasa Indonesia (kunci ditolak, model tidak ada, kuota habis, koneksi terputus).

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
