# The VM resolves this native symbol by its class and method name.
-keepclasseswithmembernames class moe.yumeyuka.markdown.compose.AndroidSvgRenderer {
    native boolean render(byte[], android.graphics.Bitmap);
}
