package top.yogiczy.mytv.tv.ui.screens.webview

// Older TV firmware can expose the framework API without a working WebView provider.
// Guard actual provider calls instead of requiring a particular vendor package.
internal inline fun <T : Any> withWebViewProvider(block: () -> T): T? = try {
    block()
} catch (_: RuntimeException) {
    null
} catch (_: LinkageError) {
    null
}
