package io.solidping.app.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotTest {
    private val stats = JSONObject(
        """{"total":9,"enabled":8,"disabled":1,"down":1,"hardDown":1,
            "byStatus":{"up":5,"down":1,"degraded":1,"warning":1}}""",
    )
    private val incidents = JSONObject(
        """{"data":[
            {"uid":"i1","number":3,"checkName":"API","startedAt":"2026-12-22T01:00:00.5Z"},
            {"uid":"i2","number":4,"title":"Outage","startedAt":"2026-12-22T01:30:00+01:00","acknowledgedAt":"2026-12-22T01:31:00Z"},
            {"uid":"i3","number":5},
            {"number":6}]}""",
    )

    private fun snapshot() = Snapshot.fromApi("acme", stats, incidents, 1_000L)

    @Test
    fun `reads the API answers`() {
        val snapshot = snapshot()
        assertEquals(listOf(8, 5, 1, 2), listOf(snapshot.enabled, snapshot.up, snapshot.down, snapshot.degraded))
        assertEquals(listOf("API", "Outage", "#5"), snapshot.incidents.map { it.title })
        assertEquals(listOf(false, true, false), snapshot.incidents.map { it.acknowledged })
        assertEquals(1_800_000L - 500, snapshot.incidents[1].startedAt - snapshot.incidents[0].startedAt + 3_600_000)
        assertEquals(1_000L, snapshot.incidents[2].startedAt)
    }

    @Test
    fun `the worst status wins`() {
        assertEquals(Snapshot.Level.DOWN, snapshot().level)
        assertEquals(Snapshot.Level.DEGRADED, snapshot().copy(down = 0).level)
        assertEquals(Snapshot.Level.UP, snapshot().copy(down = 0, degraded = 0).level)
        assertEquals(Snapshot.Level.EMPTY, snapshot().copy(down = 0, degraded = 0, enabled = 0).level)
    }

    @Test
    fun `the figure counts the checks at the worst status`() {
        assertEquals(1, snapshot().figure)
        assertEquals(2, snapshot().copy(down = 0).figure)
        assertEquals(5, snapshot().copy(down = 0, degraded = 0).figure)
        assertEquals(0, snapshot().copy(up = 0, down = 0, degraded = 0, enabled = 0).figure)
    }

    @Test
    fun `survives storage`() {
        assertEquals(snapshot(), Snapshot.fromJson(snapshot().toJson()))
        assertNull(Snapshot.fromJson(null))
        assertNull(Snapshot.fromJson("{}"))
    }
}
