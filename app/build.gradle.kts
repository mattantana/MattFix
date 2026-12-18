plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.matias.mattfix"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.matias.mattfix"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.1"

        // O POCO X7 Pro é arm64; limitar a ABI reduz muito o tamanho do APK.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        // Chave debug própria do projeto, guardada em keystore/ para a
        // assinatura ser sempre a mesma e uma versão nova instalar por
        // cima da anterior preservando os dados. Não apagar nem trocar:
        // sem ela, o Android recusa atualizar o app instalado.
        // (A chave debug original da v1.0 não foi preservada no ambiente
        // onde ela foi compilada; esta chave vale da v1.1 em diante.)
        getByName("debug") {
            storeFile = rootProject.file("keystore/mattfix-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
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
    }

    packaging {
        // extractNativeLibs=true no manifesto: as libs nativas do
        // yt-dlp/FFmpeg precisam ser extraídas para serem executadas.
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/DEPENDENCIES"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")

    // Motor yt-dlp + FFmpeg para Android (packages com.yausername.*).
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    testImplementation("junit:junit:4.13.2")
}
