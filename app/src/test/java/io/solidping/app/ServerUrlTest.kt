package io.solidping.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlTest {
    @Test
    fun `an address becomes an origin`() {
        assertEquals("https://status.acme.com", ServerUrl.normalize(" status.acme.com "))
        assertEquals("https://status.acme.com", ServerUrl.normalize("HTTPS://Status.acme.com:443/d/orgs/acme"))
        assertEquals("http://192.168.1.10:4000", ServerUrl.normalize("http://192.168.1.10:4000/"))
        assertEquals("https://acme.com:8443", ServerUrl.normalize("acme.com:8443"))
    }

    @Test
    fun `what is not an address is refused`() {
        listOf("", "  ", "ftp://acme.com", "javascript:alert(1)", "https://", "a b", "https://solidping.io@acme.com")
            .forEach { assertNull(it, ServerUrl.normalize(it)) }
    }

    @Test
    fun `same origin needs the same scheme, host and port`() {
        val server = "https://solidping.io"
        assertTrue(ServerUrl.isSameOrigin(server, "https://solidping.io/d/"))
        assertTrue(ServerUrl.isSameOrigin(server, "https://solidping.io:443/x"))
        assertFalse(ServerUrl.isSameOrigin(server, "http://solidping.io/d/"))
        assertFalse(ServerUrl.isSameOrigin(server, "https://solidping.io.acme.com/"))
        assertFalse(ServerUrl.isSameOrigin(server, "https://solidping.io:8443/"))
        assertFalse(ServerUrl.isSameOrigin(server, "about:blank"))
    }

    @Test
    fun `a notification only opens its own server`() {
        val server = "https://solidping.io"
        assertEquals("$server/d/orgs/acme/incidents/1", ServerUrl.page(server, "/d/orgs/acme/incidents/1"))
        assertEquals("$server/d/orgs/acme", ServerUrl.page(server, "$server/d/orgs/acme"))
        listOf(null, "", "//acme.com/x", "https://acme.com/", "javascript:alert(1)", "@acme.com/")
            .forEach { assertEquals("$it", "$server/d/", ServerUrl.page(server, it)) }
    }
}
