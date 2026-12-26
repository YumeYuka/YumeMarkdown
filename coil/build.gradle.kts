/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.maven.publish)
}

kotlin {
    android {}
    sourceSets {
        commonMain.dependencies {
            api(projects.compose)
            api(libs.coil.compose)
            implementation(libs.coil.network)
        }
        androidMain.dependencies { implementation(libs.ktor.android) }
        named("desktopMain") { dependencies { implementation(libs.ktor.java) } }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        wasmJsMain.dependencies { implementation(libs.ktor.js) }
    }
}
