package top.yogiczy.mytv.tv.ui.screens.webview

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WebViewProviderTest {
    @Test
    fun missingOrBrokenProviderDoesNotPreventRetry() {
        assertNull(withWebViewProvider<Any> { throw RuntimeException("Missing provider") })
        assertNull(withWebViewProvider<Any> { throw UnsatisfiedLinkError() })
        assertNull(withWebViewProvider<Any> { throw NoClassDefFoundError() })
        val view = Any()
        assertSame(view, withWebViewProvider { view })
    }

    @Test(expected = OutOfMemoryError::class)
    fun doesNotHideFatalVmErrors() {
        withWebViewProvider<Any> { throw OutOfMemoryError() }
    }
}
