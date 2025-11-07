plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.ai.talktobotar.core.realtime"
    compileSdk = 36
    defaultConfig { minSdk = 26 }


    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11"
        freeCompilerArgs = listOf("-XXLanguage:+PropertyParamAnnotationDefaultTargetMode")
    }
}

dependencies {
    // WebRTC (Google official maven)
    implementation(libs.google.webrtc)
    implementation(libs.kotlinx.coroutines.core)
    implementation("javax.inject:javax.inject:1")
// OkHttp (for token fetch, subtitles stream fallback)
    // Networking
    implementation(libs.okhttp)
    implementation(libs.moshi.kotlin)
    // WebSocket + HTTP
    implementation(libs.retrofit)
    implementation(libs.converter.moshi)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation(project(":core-data"))
    implementation(project(":core-lang"))
}
