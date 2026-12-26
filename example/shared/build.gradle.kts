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

import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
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
    applyDefaultHierarchyTemplate {
        common {
            group("nonWeb") {
                withCompilations { it.target.platformType != KotlinPlatformType.wasm }
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(projects.compose)
            implementation(libs.compose.material3)
            implementation(libs.compose.resources)
        }
        named("nonWebMain") {
            dependencies {
                implementation(libs.ktor.core)
                implementation(libs.coil.compose)
            }
        }
        androidMain.dependencies { implementation(libs.ktor.android) }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        commonTest.dependencies { implementation(kotlin("test")) }
        named("desktopMain") {
            dependencies {
                implementation(libs.coroutines.swing)
                implementation(libs.ktor.java)
            }
        }
        named("desktopTest") { dependencies { implementation(libs.ktor.mock) } }
    }
}

// Keep the example's repository-relative image paths usable offline.
val demoImages = tasks.register<Sync>("prepareDemoImages") {
    from(rootProject.file("assets/hokusai")) {
        include("*.jpg")
        into("drawable")
    }
    into(layout.buildDirectory.dir("demoImages"))
}

compose.resources {
    packageOfResClass = "moe.yumeyuka.markdown.sample.resources"
    customDirectory("commonMain", layout.dir(demoImages.map { it.destinationDir }))
}

compose.desktop.application { mainClass = "moe.yumeyuka.markdown.sample.MainKt" }
