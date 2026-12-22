package io.solidping.app.push

import io.solidping.app.text
import org.json.JSONException
import org.json.JSONObject

/** One push of the server (webpush.Message in solidping). */
data class Alert(
    val title: String,
    val body: String,
    val url: String?,
    val event: String?,
    val incidentUid: String?,
    val critical: Boolean,
) {
    /** How much noise it makes: one Android notification channel each. */
    enum class Level { CRITICAL, INCIDENT, UPDATE }

    val level: Level
        get() = when {
            critical -> Level.CRITICAL
            // A test must sound like the real thing, or it proves nothing.
            event == EVENT_TEST -> Level.CRITICAL
            event in QUIET_EVENTS -> Level.UPDATE
            else -> Level.INCIDENT
        }

    /** The organization, from the incident's address: an acknowledgement needs it. */
    val org: String? get() = url?.let { ORG.find(it)?.groupValues?.get(1) }

    val canAcknowledge: Boolean get() = incidentUid != null && org != null && event !in SETTLED_EVENTS

    companion object {
        const val EVENT_TEST = "test"
        private val SETTLED_EVENTS = setOf("incident.resolved", "incident.acknowledged")
        private val QUIET_EVENTS =
            SETTLED_EVENTS + setOf(
                "incident.unacknowledged",
                "incident.snoozed",
                "incident.unsnoozed",
                "incident.comment",
                "incident.rolled_up",
                "incident.rollup_detached",
                "incident.monitoring_interrupted",
                "incident.monitoring_resumed",
                "incident.components_changed",
                "incident.targets_changed",
                "incident.postmortem_updated",
            )
        private val ORG = Regex("/orgs/([^/?#]+)/incidents/")

        /** Null when it is not a SolidPing push. */
        fun parse(payload: String): Alert? {
            val json = try {
                JSONObject(payload)
            } catch (_: JSONException) {
                return null
            }
            return Alert(
                title = json.text("title") ?: return null,
                body = json.text("body").orEmpty(),
                url = json.text("url"),
                event = json.text("event"),
                incidentUid = json.text("incidentUid"),
                critical = json.optBoolean("critical"),
            )
        }
    }
}
