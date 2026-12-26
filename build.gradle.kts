/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.maven.publish) apply false
}

// Kotlin adds distribution repositories for browser tooling when it needs them.
allprojects {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*|com\\.google.*|androidx.*") } }
        mavenCentral()
    }
    plugins.withType<NodeJsPlugin> {
        extensions.configure<NodeJsEnvSpec> { download.set(false) }
    }
    plugins.withType<WasmNodeJsPlugin> {
        extensions.configure<WasmNodeJsEnvSpec> { download.set(false) }
    }
}

val jvmVersion = libs.versions.jvm.get()
val bytecodeTarget = JvmTarget.fromTarget(jvmVersion)
val androidApi = libs.versions.androidCompileSdk.get().toInt()
val androidMinor = libs.versions.androidCompileSdkMinor.get().toInt()
val androidMin = libs.versions.androidMinSdk.get().toInt()

subprojects {
    group = "moe.yumeyuka.markdown"
    version = providers.gradleProperty("VERSION_NAME").get()

    tasks.withType<JavaCompile>().configureEach {
        sourceCompatibility = jvmVersion
        targetCompatibility = jvmVersion
    }

    pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
        val moduleName = project.name
        extensions.configure<KotlinMultiplatformExtension> {
            targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                namespace = "moe.yumeyuka.markdown.$moduleName"
                compileSdk { version = release(androidApi) { minorApiLevel = androidMinor } }
                minSdk = androidMin
                compilerOptions.jvmTarget.set(bytecodeTarget)
            }
            jvm("desktop") { compilerOptions.jvmTarget.set(bytecodeTarget) }
            iosArm64()
            iosSimulatorArm64()
            wasmJs {
                browser {
                    testTask { useKarma { useChromeHeadless() } }
                }
            }
        }
    }
}
