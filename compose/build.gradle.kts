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
    android { withHostTestBuilder {}.configure {} }
    // Compose browser tests need webpack to bundle the Skiko runtime (CMP-4906).
    wasmJs { binaries.executable() }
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
            api(projects.core)
            implementation(libs.compose.resources)
            api(libs.compose.ui)
            api(libs.compose.foundation)
            implementation(libs.coroutines.core)
            implementation(libs.androidx.collection)
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.resvg)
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
