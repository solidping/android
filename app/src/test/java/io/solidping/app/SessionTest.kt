package io.solidping.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTest {
    private val page = "https://solidping.io/d/orgs/acme"

    @Test
    fun `reads the dashboard's session`() {
        val read = Session.parse("""{"accessToken":"a","refreshToken":"r","org":"acme"}""", page)
        assertEquals(Session.Read.SignedIn(Session("a", "r", "acme")), read)
    }

    @Test
    fun `no token is a sign-out`() =
        assertEquals(Session.Read.SignedOut, Session.parse("""{"accessToken":null,"refreshToken":null,"org":"acme"}""", page))

    @Test
    fun `no answer or no organization changes nothing`() {
        listOf(null, "null", "", """{"accessToken":"a","refreshToken":"r","org":null}""")
            .forEach { assertEquals("$it", Session.Read.Unknown, Session.parse(it, page)) }
    }

    @Test
    fun `the login page is not a sign-in yet`() {
        val tokens = """{"accessToken":"a","refreshToken":"r","org":"acme"}"""
        assertEquals(Session.Read.Unknown, Session.parse(tokens, "https://solidping.io/d/orgs/acme/login?returnTo=x"))
        val none = """{"accessToken":null}"""
        assertEquals(Session.Read.SignedOut, Session.parse(none, "https://solidping.io/d/login"))
    }

    @Test
    fun `contacts survive storage`() {
        val contacts = mapOf("acme" to Contact("c", "r", """{"endpoint":"https://acme.com/x"}"""))
        assertEquals(contacts, Contact.decode(Contact.encode(contacts)))
        assertEquals(emptyMap<String, Contact>(), Contact.decode(null))
        assertEquals(emptyMap<String, Contact>(), Contact.decode("broken"))
    }
}
