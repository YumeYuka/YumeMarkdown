/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

@file:OptIn(
    org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class,
    org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class,
)

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { kotlin("multiplatform") }

kotlin {
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_21) }
    js { nodejs() }
    wasmJs { nodejs() }
    iosArm64()
    iosSimulatorArm64()

    applyDefaultHierarchyTemplate {
        common {
            group("nonJvm") {
                withIos()
                withJs()
                withWasmJs()
            }
        }
    }

    sourceSets {
        commonMain {
            kotlin.setSrcDirs(listOf("src"))
            kotlin.exclude("test/**")
            dependencies {
                implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
                implementation("org.jetbrains:markdown:0.7.18")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            }
        }
        commonTest {
            kotlin.srcDirs("src/test/kotlin", "commonTest/kotlin")
            dependencies { implementation(kotlin("test")) }
        }
        jvmMain { kotlin.srcDir("jvmMain/kotlin") }
        named("nonJvmMain") { kotlin.srcDir("nonJvmMain/kotlin") }
    }
}
