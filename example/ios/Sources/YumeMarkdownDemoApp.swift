/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

import SwiftUI
import UIKit
import YumeMarkdownSample

@main
struct YumeMarkdownDemoApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeSampleView()
                .ignoresSafeArea() // The shared sample handles system and keyboard insets.
        }
    }
}

private struct ComposeSampleView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.mainViewController()
    }

    func updateUIViewController(_ viewController: UIViewController, context: Context) {}
}
