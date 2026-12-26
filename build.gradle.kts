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
    id("com.android.kotlin.multiplatform.library") version "9.4.1" apply false
    id("com.android.application") version "9.4.1" apply false
    kotlin("multiplatform") version "2.4.21" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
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

subprojects {
    group = "moe.yumeyuka.markdown"
    version = providers.gradleProperty("VERSION_NAME").get()

    tasks.withType<JavaCompile>().configureEach {
        sourceCompatibility = "21"
        targetCompatibility = "21"
    }

    pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
        val moduleName = project.name
        extensions.configure<KotlinMultiplatformExtension> {
            targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                namespace = "moe.yumeyuka.markdown.$moduleName"
                compileSdk { version = release(37) { minorApiLevel = 2 } }
                minSdk = 33
                compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
            }
            jvm("desktop") { compilerOptions.jvmTarget.set(JvmTarget.JVM_21) }
            iosArm64()
            iosSimulatorArm64()
            wasmJs { browser() }
            sourceSets.commonMain { kotlin.setSrcDirs(listOf("src")) }
        }
    }

    if (name != "sample" && name != "sample-android") {
        pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            apply(plugin = "com.vanniktech.maven.publish")
        }
    }
}
