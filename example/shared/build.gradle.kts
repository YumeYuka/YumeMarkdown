/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    android { withHostTestBuilder {}.configure {} }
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
            implementation(projects.compose)
            implementation(projects.material3)
            implementation(libs.compose.material3)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        named("desktopMain") {
            dependencies { implementation(libs.coroutines.swing) }
        }
    }
}

compose.desktop.application { mainClass = "moe.yumeyuka.markdown.sample.MainKt" }
