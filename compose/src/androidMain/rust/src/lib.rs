// Copyright (c) 2026 YumeYuka
// SPDX-License-Identifier: BSD-3-Clause-Clear

use resvg::{tiny_skia, usvg};
use std::sync::{Arc, LazyLock};

#[cfg(target_os = "android")]
mod android;

fn parse(xml: &str) -> Option<usvg::Tree> {
    let mut options = usvg::Options::default();
    // Match the CSS initial size used by the native scene and standalone SVG sizing.
    options.font_size = 16.0;
    // Only sanitized data URLs can supply image data. Never resolve local files or network paths.
    options.image_href_resolver.resolve_string = Box::new(|_, _| None);
    if xml.contains("<text") || xml.contains("<tspan") || xml.contains("data:image/svg+xml") {
        static FONTS: LazyLock<Arc<usvg::fontdb::Database>> = LazyLock::new(|| {
            let mut db = usvg::fontdb::Database::new();
            db.load_fonts_dir("/system/fonts");
            db.set_sans_serif_family("Roboto");
            db.set_serif_family("Noto Serif");
            db.set_monospace_family("Roboto Mono");
            db.set_cursive_family("Roboto");
            db.set_fantasy_family("Roboto");
            Arc::new(db)
        });
        options.fontdb = Arc::clone(&FONTS);
        options.font_family = "Roboto".into();
    }
    usvg::Tree::from_str(xml, &options).ok()
}

// Android's new ARGB_8888 bitmaps and tiny-skia both use premultiplied RGBA bytes.
fn draw(tree: &usvg::Tree, data: &mut [u8], width: u32, height: u32, stride: usize) -> Option<()> {
    let size = tree.size();
    let transform =
        tiny_skia::Transform::from_scale(width as f32 / size.width(), height as f32 / size.height());
    let row = width as usize * 4;
    if stride == row {
        let mut pixels = tiny_skia::PixmapMut::from_bytes(data, width, height)?;
        resvg::render(tree, transform, &mut pixels);
    } else {
        // The NDK permits padded scanlines. Do not scale the drawing to include padding.
        let mut pixels = tiny_skia::Pixmap::new(width, height)?;
        resvg::render(tree, transform, &mut pixels.as_mut());
        for (src, dst) in pixels.data().chunks_exact(row).zip(data.chunks_mut(stride)) {
            dst[..row].copy_from_slice(src);
        }
    }
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn defaults_to_sixteen_pixels_per_em() {
        let tree = parse(
            r#"<svg xmlns="http://www.w3.org/2000/svg" width="2em" height="1em">
                <rect width="100%" height="100%"/>
            </svg>"#,
        )
        .unwrap();
        assert_eq!(tree.size().width(), 32.0);
        assert_eq!(tree.size().height(), 16.0);
    }

    #[test]
    fn maps_viewbox_to_premultiplied_pixels_without_writing_padding() {
        let tree = parse(
            r##"<svg xmlns="http://www.w3.org/2000/svg" viewBox="10 20 4 2">
            <rect x="10" y="20" width="2" height="2" fill="#ff0000" opacity=".5"/>
            <rect x="12" y="20" width="2" height="2" fill="#0000ff"/>
        </svg>"##,
        )
        .unwrap();
        for stride in [32, 40] {
            let mut data = vec![0; stride * 4];
            draw(&tree, &mut data, 8, 4, stride).unwrap();
            for line in data.chunks_exact(stride) {
                assert_eq!(&line[..4], &[128, 0, 0, 128]);
                assert_eq!(&line[28..32], &[0, 0, 255, 255]);
                assert!(line[32..].iter().all(|n| *n == 0));
            }
        }
    }

    #[test]
    fn rejects_malformed_input_and_preserves_embedded_logos() {
        assert!(parse("<svg><path></svg>").is_none());
        let tree = parse(
            r#"<svg xmlns="http://www.w3.org/2000/svg" width="8" height="8">
            <image width="8" height="8" href="data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='8'%20height='8'%3E%3Crect%20width='8'%20height='8'%20fill='lime'/%3E%3C/svg%3E"/>
        </svg>"#,
        )
        .unwrap();
        let mut data = [0; 256];
        draw(&tree, &mut data, 8, 8, 32).unwrap();
        assert_eq!(&data[144..148], &[0, 255, 0, 255]);
    }
}
