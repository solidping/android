package io.solidping.app.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertTest {
    private fun alert(event: String, extra: String = "") = Alert.parse(
        """{"title":"API is down","body":"HTTP 500","url":"/d/orgs/acme/incidents/i1","event":"$event","incidentUid":"i1"$extra}""",
    )!!

    @Test
    fun `an outage is critical and can be acknowledged`() {
        val alert = alert("incident.created", ""","critical":true""")
        assertEquals(Alert.Level.CRITICAL, alert.level)
        assertEquals("acme", alert.org)
        assertTrue(alert.canAcknowledge)
    }

    @Test
    fun `the level follows the event`() {
        assertEquals(Alert.Level.INCIDENT, alert("incident.created").level)
        assertEquals(Alert.Level.INCIDENT, alert("incident.some_future_event").level)
        assertEquals(Alert.Level.UPDATE, alert("incident.comment").level)
        assertEquals(Alert.Level.CRITICAL, alert(Alert.EVENT_TEST).level)
    }

    @Test
    fun `a settled incident has nothing to acknowledge`() {
        assertEquals(Alert.Level.UPDATE, alert("incident.resolved").level)
        assertFalse(alert("incident.resolved").canAcknowledge)
        assertFalse(alert("incident.acknowledged").canAcknowledge)
    }

    @Test
    fun `an older server sends the first three fields only`() {
        val alert = Alert.parse("""{"title":"API is down","body":"HTTP 500","url":"/d/orgs/acme/incidents/i1"}""")!!
        assertEquals(Alert.Level.INCIDENT, alert.level)
        assertFalse(alert.canAcknowledge)
    }

    @Test
    fun `anything else is dropped`() {
        assertNull(Alert.parse("not json"))
        assertNull(Alert.parse("""{"body":"no title"}"""))
    }
}
