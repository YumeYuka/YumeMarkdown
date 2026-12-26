/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*|com\\.google.*|androidx.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "YumeMarkdown"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
include(":core", ":compose", ":coil", ":sketch", ":material3")

// Composite consumers need only the libraries, not the demo or its packaging tasks.
if (gradle.parent == null) include(":example:shared", ":example:android")
