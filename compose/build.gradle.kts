plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "moe.yumeyuka.markdown.compose"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig { minSdk = 33 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    sourceSets.getByName("main").kotlin.directories += "src"
    sourceSets.getByName("test").kotlin.directories += "test"
}

dependencies {
    api(project(":core"))
    api(platform("androidx.compose:compose-bom:2026.09.00"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    implementation("com.hashsequence:coil-resvg:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    testImplementation(kotlin("test-junit"))
}
