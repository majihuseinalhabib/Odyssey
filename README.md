# Odyssey

Aplikasi Android ruang kerja kolaborasi multi-AI (multi-agent workspace).

## Pilar utama
1. Diskusi multi-AI (mention model, system prompt per agen)
2. Input multimodal (gambar, PDF/teks, kode, suara)
3. Kreasi, sandbox, dan ekspor aset
4. Konfigurasi model dan BYOK (Gemini, OpenAI, Anthropic, Groq, OpenRouter)
5. AI lokal on-device (target RAM 8 GB, GGUF Q4_K_M)

## Stack
Kotlin, Jetpack Compose (Material 3), Hilt, Navigation Compose, Coroutines/Flow. Room dan jaringan menyusul.

## Struktur
```
app/src/main/java/com/odyssey
├─ OdysseyApp.kt, MainActivity.kt
├─ domain/model   (model data inti)
├─ engine         (antarmuka LlmProvider)
└─ ui             (theme, navigation, workspace, settings)
```
Folder `data/` dan `core/` ditambahkan saat dibutuhkan (Tahap 2 dan 3).

## Roadmap
1. Fondasi proyek dan arsitektur (selesai)
2. Database lokal (Room)
3. Lapisan jaringan dan BYOK
4. Chat satu AI dengan streaming
5. Multi-agen
6. Multimodal
7. Pengaturan parameter model
8. Kreasi, sandbox, ekspor
9. AI lokal on-device
10. Poles dan rilis

## Menjalankan
Buka folder ini di Android Studio (Ladybug atau lebih baru, JDK 17), tunggu Gradle sync, lalu jalankan modul `app`.
