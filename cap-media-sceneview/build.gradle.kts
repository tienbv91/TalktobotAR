plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("com.google.dagger.hilt.android")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.ai.talktobotar.cap.media.sceneview"
    compileSdk = 36
    defaultConfig { minSdk = 26 }

    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "2.0.21" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
}
dependencies {
    implementation(project(":core-contracts"))
    implementation(project(":feature-api"))
    implementation(project(":core-designsystem"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
// ARCore + SceneView
    implementation(libs.core)
    implementation(libs.sceneview)
    // Hilt
    implementation(libs.hilt.android);
    ksp(libs.hilt.android.compiler)
}
