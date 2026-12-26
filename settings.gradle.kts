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
include(":core", ":compose", ":coil", ":sketch", ":material3")

// A composite consumer needs only libraries, never sample applications or their packaging tasks.
if (gradle.parent == null) include(":sample", ":sample-android")
