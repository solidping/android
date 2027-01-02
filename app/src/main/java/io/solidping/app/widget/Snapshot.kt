package io.solidping.app.widget

import io.solidping.app.text
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeParseException

/** What the widgets show: the counts, the open incidents and the failing checks of one organization. */
data class Snapshot(
    val org: String,
    val enabled: Int,
    val up: Int,
    val down: Int,
    /** Degraded or in warning: answering, but not well. */
    val degraded: Int,
    val incidents: List<Incident>,
    /** The checks that are not up, the worst first. */
    val failing: List<FailingCheck>,
    val fetchedAt: Long,
) {
    data class Incident(
        val uid: String,
        val title: String,
        val startedAt: Long,
        val acknowledged: Boolean,
        val checkUid: String?,
    )

    data class FailingCheck(val uid: String, val name: String, val down: Boolean, val since: Long)

    enum class Level { UP, DEGRADED, DOWN, EMPTY }

    val level: Level
        get() = when {
            down > 0 -> Level.DOWN
            degraded > 0 -> Level.DEGRADED
            enabled == 0 -> Level.EMPTY
            else -> Level.UP
        }

    /** The one number to show when there is room for a single one: how many checks are at [level]. */
    val figure: Int
        get() = when (level) {
            Level.DOWN -> down
            Level.DEGRADED -> degraded
            Level.UP, Level.EMPTY -> up
        }

    /** The failing checks on one line, the worst first. */
    val failingNames: String
        get() = failing.joinToString { it.name }

    /** A check can fail without an incident: degraded, or down for too short a time. */
    val failingWithoutIncident: List<FailingCheck>
        get() = failing.filter { check -> incidents.none { it.checkUid == check.uid } }

    /** The dashboard page that explains the status: the failing check, or the list of them. */
    val page: String
        get() = when {
            level == Level.UP || level == Level.EMPTY || failing.isEmpty() -> "/d/"
            failing.size == 1 -> checkPage(failing.single())
            else -> "/d/orgs/$org/checks?status=down,degraded,warning"
        }

    fun checkPage(check: FailingCheck) = "/d/orgs/$org/checks/${check.uid}"

    fun toJson(): String = JSONObject()
        .put("org", org).put("enabled", enabled).put("up", up).put("down", down).put("degraded", degraded)
        .put("fetchedAt", fetchedAt)
        .put(
            "incidents",
            JSONArray(
                incidents.map {
                    JSONObject().put("uid", it.uid).put("title", it.title)
                        .put("startedAt", it.startedAt).put("acknowledged", it.acknowledged)
                        .put("checkUid", it.checkUid)
                },
            ),
        )
        .put(
            "failing",
            JSONArray(
                failing.map {
                    JSONObject().put("uid", it.uid).put("name", it.name).put("down", it.down).put("since", it.since)
                },
            ),
        )
        .toString()

    companion object {
        /** From GET checks/stats?with=counts, GET incidents?state=active and GET checks?status=down,degraded,warning. */
        fun fromApi(org: String, stats: JSONObject, incidents: JSONObject, checks: JSONObject, now: Long): Snapshot {
            val byStatus = stats.optJSONObject("byStatus") ?: JSONObject()
            return Snapshot(
                org = org,
                enabled = stats.optInt("enabled"),
                up = byStatus.optInt("up"),
                down = stats.optInt("down"),
                degraded = byStatus.optInt("degraded") + byStatus.optInt("warning"),
                incidents = incidents.optJSONArray("data").objects().mapNotNull { incident(it, now) },
                failing = checks.optJSONArray("data").objects().mapNotNull { failingCheck(it, now) }
                    .sortedWith(compareByDescending<FailingCheck> { it.down }.thenByDescending { it.since }),
                fetchedAt = now,
            )
        }

        private fun incident(json: JSONObject, now: Long): Incident? {
            val uid = json.text("uid") ?: return null
            val number = json.optLong("number")
            return Incident(
                uid = uid,
                title = json.text("checkName") ?: json.text("title") ?: "#$number",
                startedAt = json.text("startedAt")?.let(::millis) ?: now,
                acknowledged = json.text("acknowledgedAt") != null,
                checkUid = json.text("checkUid"),
            )
        }

        private fun failingCheck(json: JSONObject, now: Long): FailingCheck? {
            val uid = json.text("uid") ?: return null
            return FailingCheck(
                uid = uid,
                name = json.text("name") ?: json.text("slug") ?: uid,
                down = json.text("status") == "down",
                since = json.text("statusChangedAt")?.let(::millis) ?: now,
            )
        }

        fun fromJson(text: String?): Snapshot? = try {
            text?.let(::JSONObject)?.run {
                Snapshot(
                    org = getString("org"),
                    enabled = getInt("enabled"),
                    up = getInt("up"),
                    down = getInt("down"),
                    degraded = getInt("degraded"),
                    incidents = getJSONArray("incidents").objects().map {
                        Incident(
                            it.getString("uid"), it.getString("title"), it.getLong("startedAt"),
                            it.getBoolean("acknowledged"), it.text("checkUid"),
                        )
                    },
                    // Absent from what version 0.1.1 stored.
                    failing = optJSONArray("failing").objects().map {
                        FailingCheck(it.getString("uid"), it.getString("name"), it.getBoolean("down"), it.getLong("since"))
                    },
                    fetchedAt = getLong("fetchedAt"),
                )
            }
        } catch (_: JSONException) {
            null
        }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

        private fun millis(rfc3339: String): Long? = try {
            Instant.parse(rfc3339).toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
