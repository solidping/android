package io.solidping.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTest {
    @Test
    fun `reads the dashboard's session`() {
        val read = Session.parse("""{"accessToken":"a","refreshToken":"r","org":"acme"}""")
        assertEquals(Session.Read.SignedIn(Session("a", "r", "acme")), read)
    }

    @Test
    fun `no token is a sign-out`() =
        assertEquals(Session.Read.SignedOut, Session.parse("""{"accessToken":null,"refreshToken":null,"org":"acme"}"""))

    @Test
    fun `no answer or no organization changes nothing`() {
        listOf(null, "null", "", """{"accessToken":"a","refreshToken":"r","org":null}""")
            .forEach { assertEquals("$it", Session.Read.Unknown, Session.parse(it)) }
    }

    @Test
    fun `contacts survive storage`() {
        val contacts = mapOf("acme" to Contact("c", "r", """{"endpoint":"https://acme.com/x"}"""))
        assertEquals(contacts, Contact.decode(Contact.encode(contacts)))
        assertEquals(emptyMap<String, Contact>(), Contact.decode(null))
        assertEquals(emptyMap<String, Contact>(), Contact.decode("broken"))
    }
}
