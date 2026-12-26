/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import moe.yumeyuka.markdown.sample.Sample

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Sample() }
    }
}
