plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.zovial.goscrap"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.emergent.scrapifypickup.j88y76"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "1.0.6"

        ndk {
            // Exclude emulator-only x86/x86_64 WebRTC binaries to keep APK under 50 MB
            // while supporting all 64-bit and 32-bit physical Android phones.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        buildConfigField("String", "API_BASE_URL", "\"https://go-scrap.onrender.com/api/v1/\"")
        buildConfigField("String", "SOCKET_URL", "\"https://go-scrap.onrender.com\"")
        buildConfigField("String", "POCKETBASE_BASE_URL", "\"https://zovial.in/hcgi/platform/\"")
        buildConfigField("String", "SUPPORT_EMAIL", "\"zovialprivatelimited@gmail.com\"")
        buildConfigField("String", "CONTACT_PHONE", "\"+917092629836\"")
        buildConfigField("String", "PICKUP_HOTLINE", "\"+917092616326\"")
    }

    buildTypes {
        val onlineApiUrl = (project.findProperty("GOSCRAP_API_URL") as String?)
        val onlineSocketUrl = (project.findProperty("GOSCRAP_SOCKET_URL") as String?)

        debug {
            // Keep Play Store installation untouched on the paired physical device.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            val apiUrl = onlineApiUrl ?: "https://go-scrap.onrender.com/api/v1/"
            val socketUrl = onlineSocketUrl ?: "https://go-scrap.onrender.com"
            buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
            buildConfigField("String", "SOCKET_URL", "\"$socketUrl\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val apiUrl = onlineApiUrl ?: "https://go-scrap.onrender.com/api/v1/"
            val socketUrl = onlineSocketUrl ?: "https://go-scrap.onrender.com"
            buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
            buildConfigField("String", "SOCKET_URL", "\"$socketUrl\"")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.google.material)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.sse)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.firebase.messaging)
    implementation(libs.socket.io.client) {
        exclude(group = "org.json", module = "json")
    }
    implementation(libs.androidx.emoji2.emojipicker)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.stream.webrtc.android)
}
