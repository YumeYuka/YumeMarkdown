plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    android {}
    sourceSets.commonMain.dependencies {
        api(project(":compose"))
        implementation("org.jetbrains.compose.material3:material3:1.13.0")
    }
}
