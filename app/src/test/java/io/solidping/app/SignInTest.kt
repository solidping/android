package io.solidping.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInTest {
    private val server = "https://solidping.io"

    @Test
    fun `the challenge is the RFC 7636 example`() = assertEquals(
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
        Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
    )

    @Test
    fun `a verifier has the length the RFC asks for and never repeats`() {
        assertEquals(43, Pkce.newVerifier().length)
        assertFalse(Pkce.newVerifier() == Pkce.newVerifier())
    }

    @Test
    fun `recognizes provider logins`() {
        assertTrue(SignIn.isProviderLogin(server, "$server/api/v1/auth/google/login?org=acme"))
        assertFalse(SignIn.isProviderLogin(server, "$server/api/v1/auth/login"))
        assertFalse(SignIn.isProviderLogin(server, "$server/d/orgs/acme/login"))
        assertFalse(SignIn.isProviderLogin(server, "https://acme.com/api/v1/auth/google/login"))
    }

    @Test
    fun `provider sign-in needs a server that returns to the app`() {
        listOf("0.73.0", "v0.73.9", "0.9.0").forEach { assertFalse(it, SignIn.isSupportedBy(it)) }
        listOf("0.74.0", "v0.74.0", "0.100.0", "1.0.0", "dev").forEach { assertTrue(it, SignIn.isSupportedBy(it)) }
    }

    @Test
    fun `the browser login returns to the app`() {
        val redirect = "redirect_uri=%2Fd%2Fauth%2Fapp%3Fclient%3Dandroid%26challenge%3Dabc"
        assertEquals(
            "$server/api/v1/auth/google/login?org=acme&invite=a%20b&$redirect",
            SignIn.browserUrl("$server/api/v1/auth/google/login?org=acme&redirect_uri=%2Fd%2F&invite=a%20b#x", "abc"),
        )
        assertEquals("$server/api/v1/auth/google/login?$redirect", SignIn.browserUrl("$server/api/v1/auth/google/login", "abc"))
    }

    @Test
    fun `reads how the sign-in ended`() {
        assertEquals(SignIn.Result.Code("a+b"), SignIn.parseReturn("${SignIn.RETURN_URL}?code=a%2Bb"))
        assertEquals(
            SignIn.Result.Code("c", "acme"),
            SignIn.parseReturn("${SignIn.RETURN_URL}?code=c&membershipPending=acme"),
        )
        assertEquals(
            SignIn.Result.Failed("Not allowed"),
            SignIn.parseReturn("${SignIn.RETURN_URL}?error=access_denied&error_description=Not+allowed"),
        )
        assertEquals(SignIn.Result.Failed("access_denied"), SignIn.parseReturn("${SignIn.RETURN_URL}?error=access_denied"))
        assertNull(SignIn.parseReturn(SignIn.RETURN_URL))
        assertNull(SignIn.parseReturn("https://solidping.io/d/auth/app?code=c"))
        assertNull(SignIn.parseReturn("io.solidping.app://other?code=c"))
    }

    @Test
    fun `the verifier stays in the fragment`() {
        assertEquals(
            "$server/d/auth/complete?code=a%2Bb#verifier=v",
            SignIn.completeUrl(server, SignIn.Result.Code("a+b"), "v"),
        )
        assertEquals(
            "$server/d/auth/complete?code=c&membershipPending=acme#verifier=v",
            SignIn.completeUrl(server, SignIn.Result.Code("c", "acme"), "v"),
        )
    }
}
