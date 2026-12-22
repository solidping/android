package io.solidping.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewVersionTest {
    @Test
    fun `only a version known to be too old is refused`() {
        assertTrue(WebViewVersion.isOutdated("58.0.3029.125"))
        assertTrue(WebViewVersion.isOutdated("110.0.5481.65"))
        assertFalse(WebViewVersion.isOutdated("111.0.5563.15"))
        assertFalse(WebViewVersion.isOutdated("Vendor build"))
        assertFalse(WebViewVersion.isOutdated(null))
    }
}
