/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(
    org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class,
    org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class,
)

import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import javax.inject.Inject

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.maven.publish)
}

compose.resources {
    packageOfResClass = "moe.yumeyuka.markdown.compose.resources"
}

kotlin {
    android {
        withHostTestBuilder {}.configure {}
        optimization.consumerKeepRules.apply {
            publish = true
            file("consumer-rules.pro")
        }
    }
    // Compose browser tests need webpack to bundle the Skiko runtime (CMP-4906).
    wasmJs { binaries.executable() }
    applyDefaultHierarchyTemplate {
        common {
            group("skia") {
                withIos()
                group("desktopWeb") {
                    withJvm()
                    withWasmJs()
                }
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            implementation(libs.compose.resources)
            api(libs.compose.ui)
            api(libs.compose.foundation)
            implementation(libs.coroutines.core)
            implementation(libs.androidx.collection)
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.coroutines.android)
        }
        named("skiaMain") {
            dependencies {
                api(libs.skia.ui)
                api(libs.skia.foundation)
                implementation(libs.skiko)
                implementation(libs.ksoup)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        named("desktopTest") {
            dependencies { implementation(libs.coroutines.swing) }
        }
    }
}

// Only Android packaging needs Rust. Maven consumers get the finished JNI libraries in the AAR.
abstract class BuildSvgRenderer : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val crate: DirectoryProperty
    @get:Input abstract val api: Property<String>
    @get:Input abstract val ndkVersion: Property<String>
    @get:Internal abstract val sdk: DirectoryProperty
    @get:LocalState abstract val cargoTarget: DirectoryProperty
    @get:OutputDirectory abstract val libraries: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        val targets = mapOf(
            "arm64-v8a" to "aarch64-linux-android",
            "armeabi-v7a" to "armv7-linux-androideabi",
            "x86" to "i686-linux-android",
            "x86_64" to "x86_64-linux-android",
        )
        val host = when {
            System.getProperty("os.name").startsWith("Windows") -> "windows"
            System.getProperty("os.name").startsWith("Mac") -> "darwin"
            else -> "linux"
        }
        val bin = sdk.get().asFile.resolve("ndk/${ndkVersion.get()}/toolchains/llvm/prebuilt/$host-x86_64/bin")
        val clang = bin.resolve(if (host == "windows") "clang.exe" else "clang")
        check(clang.isFile) { "Install the Android NDK with sdkmanager \"ndk;${ndkVersion.get()}\"" }
        val targetDir = cargoTarget.get().asFile
        exec.exec {
            workingDir(crate)
            commandLine("cargo", "build", "--release", "--locked", "--target-dir", targetDir)
            for (target in targets.values) {
                args("--target", target)
                val key = "CARGO_TARGET_" + target.uppercase().replace('-', '_')
                val triple = target.replace("armv7-", "armv7a-")
                environment("${key}_LINKER", clang.absolutePath)
                environment("${key}_RUSTFLAGS", "-Clink-arg=--target=$triple${api.get()} -Clink-arg=-Wl,-z,max-page-size=16384")
            }
        }
        for ((abi, target) in targets) {
            val library = "libyumemarkdown_svg.so"
            targetDir.resolve("$target/release/$library").copyTo(
                libraries.get().asFile.resolve("$abi/$library"), overwrite = true,
            )
        }
    }
}

extensions.configure<KotlinMultiplatformAndroidComponentsExtension> {
    val render = tasks.register<BuildSvgRenderer>("buildAndroidSvgRenderer") {
        crate.set(layout.projectDirectory.dir("src/androidMain/rust"))
        api.set(libs.versions.androidMinSdk)
        ndkVersion.set(libs.versions.androidNdk)
        sdk.set(sdkComponents.sdkDirectory)
        cargoTarget.set(layout.buildDirectory.dir("cargo"))
    }
    onVariants { variant ->
        variant.sources.jniLibs!!.addGeneratedSourceDirectory(render, BuildSvgRenderer::libraries)
    }
}
