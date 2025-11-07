plugins {
    id("com.android.library")
    kotlin("android")
}

android {
    namespace = "com.ai.talktobotar.core.assets"
    compileSdk = 36

    // 👇 Cho Gradle biết thư mục assets
    sourceSets["main"].assets.srcDirs("src/main/assets")

    defaultConfig {
        minSdk = 26
    }
}
