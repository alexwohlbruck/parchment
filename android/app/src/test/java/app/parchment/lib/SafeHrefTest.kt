package app.parchment.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafeHrefTest {
    @Test fun `keeps safe schemes`() {
        listOf("https://a.example/x", "http://a.example", "tel:+1 980 355 0513", "mailto:a@b.example").forEach { assertEquals(it, safeHref(it)) }
    }

    @Test fun `drops anything else`() {
        listOf("javascript:alert(1)", "www.example.com", "", null, "https://", "ftp://a.example").forEach { assertNull(it.toString(), safeHref(it)) }
    }
}
