plugins {
    id("com.android.library") version "9.4.1" apply false
    kotlin("jvm") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

subprojects {
    group = "moe.yumeyuka.markdown"
    version = "0.1.0-SNAPSHOT"
}
