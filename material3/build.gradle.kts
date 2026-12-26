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
        implementation("org.jetbrains.compose.material3:material3:1.13.0")
    }
}
