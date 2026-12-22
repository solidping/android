package io.solidping.app.widget

import io.solidping.app.text
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeParseException

/** What the widgets show: the counts and the open incidents of one organization. */
data class Snapshot(
    val org: String,
    val enabled: Int,
    val up: Int,
    val down: Int,
    /** Degraded or in warning: answering, but not well. */
    val degraded: Int,
    val incidents: List<Incident>,
    val fetchedAt: Long,
) {
    data class Incident(val uid: String, val title: String, val startedAt: Long, val acknowledged: Boolean)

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

    fun toJson(): String = JSONObject()
        .put("org", org).put("enabled", enabled).put("up", up).put("down", down).put("degraded", degraded)
        .put("fetchedAt", fetchedAt)
        .put(
            "incidents",
            JSONArray(
                incidents.map {
                    JSONObject().put("uid", it.uid).put("title", it.title)
                        .put("startedAt", it.startedAt).put("acknowledged", it.acknowledged)
                },
            ),
        )
        .toString()

    companion object {
        /** From GET checks/stats?with=counts and GET incidents?state=active. */
        fun fromApi(org: String, stats: JSONObject, incidents: JSONObject, now: Long): Snapshot {
            val byStatus = stats.optJSONObject("byStatus") ?: JSONObject()
            return Snapshot(
                org = org,
                enabled = stats.optInt("enabled"),
                up = byStatus.optInt("up"),
                down = stats.optInt("down"),
                degraded = byStatus.optInt("degraded") + byStatus.optInt("warning"),
                incidents = incidents.optJSONArray("data").objects().mapNotNull { incident(it, now) },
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
                        Incident(it.getString("uid"), it.getString("title"), it.getLong("startedAt"), it.getBoolean("acknowledged"))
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
