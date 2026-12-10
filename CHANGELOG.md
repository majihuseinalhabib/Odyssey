# Catatan Perubahan

## 0.9
- AI lokal di HP: jalankan model langsung di perangkat tanpa internet dan tanpa kunci API, memakai mesin LiteRT-LM milik Google (berkas .litertlm).
- Pengaturan, bagian Model di HP: unduh Gemma 4 E2B dengan satu ketukan (unduhan bisa dilanjutkan bila terputus), unduh dari alamat lain, atau impor berkas dari HP. Model bisa dihapus untuk melepas ruang.
- Penyedia baru "Di HP (lokal)" di editor agen dengan pilihan model terpasang. Suhu dan Top-P berlaku; batas panjang jawaban dan lampiran gambar, PDF, dan suara belum didukung model lokal, sehingga AI diberi catatan.
- Model dimuat ke RAM saat jawaban pertama dan dilepas otomatis setelah 5 menit tidak dipakai.

## 0.8
- Jawaban AI kini tampil rapi dengan Markdown: judul, tebal, miring, coret, daftar, kutipan, garis pemisah, tabel, dan teks kode.
- Blok kode punya tombol Salin dan Simpan (ke berkas dengan ekstensi sesuai bahasa). Blok HTML dan SVG punya tombol Pratinjau.
- Pratinjau berjalan di sandbox dalam aplikasi: JavaScript boleh berjalan, tetapi tanpa internet, tanpa akses berkas, dan tidak bisa membuka alamat lain.
- Setiap jawaban selesai punya tombol Salin dan Simpan (berkas .md) untuk membawa hasil AI keluar dari aplikasi.

## 0.7
- Parameter model per agen di editor agen: gaya menjawab (Presisi, Seimbang, Kreatif), penggeser Suhu dan Top-P, serta panjang jawaban maksimal, masing-masing dengan penjelasan singkat.
- Batas disesuaikan penyedia: untuk Anthropic suhu dibatasi 0 sampai 1 dan Top-P disembunyikan karena tidak dipakai.
- Daftar agen menampilkan ringkasan parameter tiap agen.
- Perbaikan: gambar kini bisa dilampirkan (sebelumnya salah dibaca gagal), dan model teks Groq tidak lagi menolak pesan bergambar karena gambar hanya dikirim ke model yang mendukungnya.

## 0.6
- Lampiran di chat: gambar (dikecilkan otomatis), PDF, berkas teks/kode, dan rekaman suara lewat tombol klip kertas. Teks dan kode dibaca langsung oleh semua model; gambar didukung semua penyedia, PDF oleh Gemini, OpenAI, Anthropic, dan OpenRouter, suara oleh Gemini.
- Bila penyedia belum mendukung suatu lampiran, lampiran itu tidak dikirim dan AI diberi tahu lewat catatan, bukan gagal diam-diam.
- Lampiran disalin ke penyimpanan privat aplikasi dan ikut terhapus bersama pesannya. Hanya 4 pesan terakhir yang membawa berkas biner yang dikirim ulang agar kuota token hemat.
- Rekam suara hingga 5 menit dengan izin mikrofon yang diminta saat pertama dipakai.

## 0.5
- Diskusi multi-AI: pilih beberapa agen saat membuat diskusi, dan ubah pesertanya kapan saja lewat ikon peserta di layar chat.
- Panggil agen tertentu dengan @Nama (atau @semua). Tanpa sebutan, semua peserta menjawab bergantian dan masing-masing membaca jawaban agen sebelumnya. Chip @Nama di atas kolom pesan mempermudah pengetikan.
- Tombol Ronde lagi: semua agen menjawab lagi tanpa pesan baru, supaya mereka bisa saling menanggapi, bertukar pikiran, atau berdebat.
- Peran (system prompt) tiap agen berlaku sendiri-sendiri; setiap agen diberi tahu siapa peserta lain agar tidak tertukar. Gelembung tiap agen berbeda warna.
- Jawaban yang gagal hanya mengulang agen yang bersangkutan, tanpa mengganggu jawaban agen lain.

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
