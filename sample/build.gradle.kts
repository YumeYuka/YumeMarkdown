/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    android {}
    wasmJs {
        browser { commonWebpackConfig { outputFileName = "sample.js" } }
        binaries.executable()
    }
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "YumeMarkdownSample"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":compose"))
            implementation(project(":material3"))
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
        }
        named("desktopMain") {
            kotlin.srcDir("desktopMain/kotlin")
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0") }
        }
        iosMain { kotlin.srcDir("iosMain/kotlin") }
        wasmJsMain { kotlin.srcDir("wasmJsMain/kotlin") }
    }
}

compose.desktop.application { mainClass = "moe.yumeyuka.markdown.sample.MainKt" }
