/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

compose.resources {
    packageOfResClass = "moe.yumeyuka.markdown.compose.resources"
}

kotlin {
    android { withHostTestBuilder {}.configure {} }
    applyDefaultHierarchyTemplate {
        common {
            group("skia") {
                withJvm()
                withIos()
                withWasmJs()
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation("org.jetbrains.compose.components:components-resources:1.13.0")
            api("org.jetbrains.compose.ui:ui:1.13.0")
            api("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            implementation("androidx.collection:collection:1.6.0")
            implementation("com.squareup.okio:okio:3.19.0")
        }
        androidMain {
            kotlin.srcDir("androidMain/kotlin")
            dependencies {
                implementation("com.hashsequence:coil-resvg:1.2.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
            }
        }
        named("skiaMain") {
            kotlin.srcDir("skiaMain/kotlin")
            dependencies {
                // SVGDOM.Builder requires Skiko 0.158. Keep its Compose ABI off Android.
                api("org.jetbrains.compose.ui:ui:1.14.0-alpha01")
                api("org.jetbrains.compose.foundation:foundation:1.14.0-alpha01")
                implementation("org.jetbrains.skiko:skiko:0.158.0")
                implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
            }
        }
        named("desktopMain") {
            kotlin.srcDir("desktopMain/kotlin")
        }
        iosMain { kotlin.srcDir("iosMain/kotlin") }
        wasmJsMain { kotlin.srcDir("wasmJsMain/kotlin") }
        named("androidHostTest") {
            kotlin.srcDir("test")
            dependencies { implementation(kotlin("test-junit")) }
        }
        named("desktopTest") {
            kotlin.srcDirs("test", "desktopTest/kotlin")
            dependencies {
                implementation(kotlin("test-junit"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
            }
        }
    }
}
