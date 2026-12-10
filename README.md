# Odyssey

Aplikasi Android ruang kerja kolaborasi multi-AI (multi-agent workspace).

**Situs:** https://majihuseinalhabib.github.io/Odyssey/ | **Unduh APK:** [halaman Releases](https://github.com/majihuseinalhabib/Odyssey/releases) (Stabil, Beta, atau Alpha; setiap build tersimpan permanen) atau langsung [rilis Beta terbaru](https://github.com/majihuseinalhabib/Odyssey/releases/tag/beta-terbaru)

## Indeks

| Halaman | Isi |
|---|---|
| [Beranda](https://majihuseinalhabib.github.io/Odyssey/) | Pengenalan dan cara memasang |
| [Catatan Perubahan](https://majihuseinalhabib.github.io/Odyssey/changelog.html) ([CHANGELOG.md](CHANGELOG.md)) | Perubahan setiap versi; daftar build ada di [Releases](https://github.com/majihuseinalhabib/Odyssey/releases) |
| [Kebijakan Privasi](https://majihuseinalhabib.github.io/Odyssey/privacy.html) | Data apa yang disimpan dan ke mana data dikirim |
| [Ketentuan Layanan](https://majihuseinalhabib.github.io/Odyssey/terms.html) | Syarat penggunaan |

## Pilar utama
1. Diskusi multi-AI (mention model, system prompt per agen)
2. Input multimodal (gambar, PDF/teks, kode, suara)
3. Kreasi, sandbox, dan ekspor aset
4. Konfigurasi model dan BYOK (Gemini, OpenAI, Anthropic, Groq, OpenRouter)
5. AI lokal on-device (target RAM 8 GB, GGUF Q4_K_M)

## Stack
Kotlin, Jetpack Compose (Material 3), Hilt, Navigation Compose, Coroutines/Flow. Room untuk database lokal, OkHttp untuk jaringan.

## Struktur
```
app/src/main/java/com/odyssey
├─ OdysseyApp.kt, MainActivity.kt
├─ core/di        (modul Hilt)
├─ data           (local: Room; remote: klien penyedia AI; secure: penyimpanan kunci; repository)
├─ domain/model   (model data inti)
├─ engine         (antarmuka LlmProvider)
├─ update         (pembaruan aplikasi dari GitHub Releases)
└─ ui             (theme, navigation, workspace, chat, agents, settings)
```

## Roadmap
1. Fondasi proyek dan arsitektur (selesai)
2. Database lokal (Room) (selesai)
3. Lapisan jaringan dan BYOK (selesai)
4. Chat satu AI dengan streaming (selesai)
5. Multi-agen (selesai)
6. Multimodal (selesai)
7. Pengaturan parameter model (selesai)
8. Kreasi, sandbox, ekspor (selesai)
9. AI lokal on-device (selesai)
10. Poles dan rilis (aktifkan R8)

## Build dan rilis otomatis

Dibuild oleh GitHub Actions (`.github/workflows/build.yml`) dan diterbitkan sebagai rilis. Push ke `main` menghasilkan Beta, push ke cabang lain menghasilkan Alpha (eksperimental), dan Stabil lewat Run workflow dengan opsi stabil. Setiap build menjadi rilis arsip permanen `v<versi>-<jalur>.<nomor>`, ditambah penunjuk `alpha-terbaru`, `beta-terbaru`, `stabil-terbaru` yang dipakai pembaruan di aplikasi. Catatan rilis disusun otomatis dari riwayat commit dan `CHANGELOG.md`. Halaman web ada di folder `docs/` dan diterbitkan lewat GitHub Pages.

### Penandatanganan
Kunci rilis tidak disimpan di repositori. Isi di Settings, Secrets and variables, Actions:
- `KUNCI_BASE64`: berkas keystore (.jks) yang di-encode base64
- `KUNCI_SANDI`: sandi keystore (dan kunci)
- `KUNCI_ALIAS` (opsional): alias kunci, bawaannya `odyssey`

Bila belum diisi, build tetap berjalan dengan kunci debug, tetapi APK-nya tidak bisa menimpa APK yang ditandatangani kunci rilis. Aktifkan GitHub Pages di Settings, Pages, Source: GitHub Actions.

## Versi
Versi ada di `app/build.gradle.kts` (`versionName`); nomor build naik otomatis. Setiap perubahan dicatat di [CHANGELOG.md](CHANGELOG.md), dan judul versinya harus sama dengan `versionName` supaya masuk ke catatan rilis.

## Menjalankan lokal
Buka folder ini di Android Studio (Ladybug atau lebih baru, JDK 17), tunggu Gradle sync, lalu jalankan modul `app`.
