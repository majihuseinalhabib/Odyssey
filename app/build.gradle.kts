plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.odyssey"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.odyssey"
        minSdk = 26
        targetSdk = 35
        // Nomor build otomatis dari GitHub Actions (dikirim lewat -PbuildNumber).
        versionCode = project.findProperty("buildNumber")?.toString()?.toIntOrNull()?.plus(1000) ?: 3
        versionName = "0.9"
        // Jalur rilis APK ini (stabil, beta, atau alpha). Diisi oleh GitHub Actions; dipakai aplikasi
        // sebagai pilihan awal jalur pembaruan.
        val saluranBuild = project.findProperty("saluranBuild")?.toString() ?: "stabil"
        buildConfigField("String", "SALURAN_BUILD", "\"$saluranBuild\"")

        // Target HP kelas menengah: cukup arm64, APK lebih kecil.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Kunci rilis TIDAK disimpan di repositori. GitHub Actions memasangnya dari Secrets
    // (KUNCI_BASE64, KUNCI_SANDI, opsional KUNCI_ALIAS) lewat variabel lingkungan di bawah.
    signingConfigs {
        create("rilis") {
            val berkas = System.getenv("KUNCI_FILE")?.takeIf { it.isNotBlank() }
            if (berkas != null) {
                val sandi = System.getenv("KUNCI_SANDI")
                storeFile = file(berkas)
                storePassword = sandi
                keyAlias = System.getenv("KUNCI_ALIAS")?.takeIf { it.isNotBlank() } ?: "odyssey"
                keyPassword = sandi
            }
        }
    }

    buildTypes {
        release {
            // Tanpa kunci rilis (misalnya build lokal), APK memakai kunci debug agar tetap bisa dipasang.
            signingConfig = if (System.getenv("KUNCI_FILE").isNullOrBlank()) {
                signingConfigs.getByName("debug")
            } else {
                signingConfigs.getByName("rilis")
            }
            // R8 baru diaktifkan di Tahap 10 setelah semua fitur selesai dan diuji.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        // LiteRT-LM dibangun dengan Kotlin yang lebih baru; izinkan membaca metadatanya.
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// Skema database diekspor supaya perubahan struktur bisa ditinjau dan diuji migrasinya.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Mesin AI di HP (Google LiteRT-LM). Versi 0.19.1: yang terbaru dengan bytecode Java 21 (0.20+ butuh alat build lebih baru).
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.navigation.compose)

    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)

    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.compose.ui.tooling)
}
