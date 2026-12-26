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
        api("io.coil-kt.coil3:coil-compose:3.6.0")
        implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.0")
    }
    sourceSets {
        androidMain.dependencies { implementation("io.ktor:ktor-client-android:3.4.3") }
        named("desktopMain") { dependencies { implementation("io.ktor:ktor-client-java:3.4.3") } }
        iosMain.dependencies { implementation("io.ktor:ktor-client-darwin:3.4.3") }
        wasmJsMain.dependencies { implementation("io.ktor:ktor-client-js:3.4.3") }
    }
}
