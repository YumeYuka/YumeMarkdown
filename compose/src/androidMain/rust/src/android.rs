// Copyright (c) 2026 YumeYuka
// SPDX-License-Identifier: BSD-3-Clause-Clear

use jni::objects::{JByteArray, JObject};
use jni::sys::jboolean;
use jni::JNIEnv;
use ndk::bitmap::{Bitmap, BitmapFormat};
use std::panic::{catch_unwind, AssertUnwindSafe};

// The only caller passes a fresh mutable bitmap. Neither the object nor its pixels escape JNI.
#[no_mangle]
pub extern "system" fn Java_moe_yumeyuka_markdown_compose_AndroidSvgRenderer_render(
    env: JNIEnv,
    _owner: JObject,
    markup: JByteArray,
    target: JObject,
) -> jboolean {
    // Never unwind across JNI or replace a pending VM exception with a rendering error.
    catch_unwind(AssertUnwindSafe(|| render(env, markup, target)))
        .is_ok_and(|outcome| outcome.is_some()) as jboolean
}

fn render(env: JNIEnv, markup: JByteArray, target: JObject) -> Option<()> {
    let xml = env.convert_byte_array(markup).ok()?;
    let tree = super::parse(std::str::from_utf8(&xml).ok()?)?;
    // SAFETY: the JVM holds a local reference to this non-null Bitmap until the call returns.
    let bitmap = unsafe { Bitmap::from_jni(env.get_raw(), target.as_raw()) };
    let info = bitmap.info().ok()?;
    let (width, height, stride) = (info.width(), info.height(), info.stride() as usize);
    let row = (width as usize).checked_mul(4)?;
    if info.format() != BitmapFormat::RGBA_8888 || stride < row || row == 0 || height == 0 {
        return None;
    }
    let len = stride.checked_mul(height as usize - 1)?.checked_add(row)?;
    if len > isize::MAX as usize {
        return None;
    }
    let address = bitmap.lock_pixels().ok()?;
    let _lock = PixelLock(&bitmap);
    // SAFETY: exclusive access while locked. Only include the actual pixels of the last row.
    let bytes = unsafe { std::slice::from_raw_parts_mut(address.cast::<u8>(), len) };
    super::draw(&tree, bytes, width, height, stride)
}

struct PixelLock<'a>(&'a Bitmap);

impl Drop for PixelLock<'_> {
    fn drop(&mut self) {
        let _ = self.0.unlock_pixels();
    }
}
