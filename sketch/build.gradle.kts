/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    android {}
    sourceSets.commonMain.dependencies {
        api(project(":compose"))
        api("io.github.panpf.sketch4:sketch-compose:4.7.0")
        implementation("io.github.panpf.sketch4:sketch-http-ktor3:4.7.0")
    }
}
