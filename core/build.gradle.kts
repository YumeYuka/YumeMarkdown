plugins { kotlin("jvm") }

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    sourceSets.getByName("main").kotlin.setSrcDirs(listOf("src"))
    sourceSets.getByName("main").kotlin.exclude("test/**")
    sourceSets.getByName("test").kotlin.setSrcDirs(listOf("src/test/kotlin"))
}

dependencies {
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation(kotlin("test"))
}
