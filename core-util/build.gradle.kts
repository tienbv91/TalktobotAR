plugins {
    id("java-library")
    alias(libs.plugins.jetbrains.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    // BẮT BUỘC cho launch/delay/isActive...
    implementation(libs.kotlinx.coroutines.core)
    // (tuỳ chọn) test helpers
    testImplementation(kotlin("test"))
}
