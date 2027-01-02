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
            {"uid":"i1","number":3,"checkName":"API","checkUid":"c3","startedAt":"2026-12-22T01:00:00.5Z"},
            {"uid":"i2","number":4,"title":"Outage","startedAt":"2026-12-22T01:30:00+01:00","acknowledgedAt":"2026-12-22T01:31:00Z"},
            {"uid":"i3","number":5},
            {"number":6}]}""",
    )

    private val checks = JSONObject(
        """{"data":[
            {"uid":"c1","name":"Shop","status":"degraded","statusChangedAt":"2026-12-22T00:00:00Z"},
            {"uid":"c2","slug":"blog","status":"warning","statusChangedAt":"2026-12-22T01:00:00Z"},
            {"uid":"c3","name":"API","status":"down"},
            {"name":"no uid"}]}""",
    )

    private fun snapshot() = Snapshot.fromApi("acme", stats, incidents, checks, 1_000L)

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
    fun `lists the failing checks, the worst first`() {
        assertEquals(listOf("API", "blog", "Shop"), snapshot().failing.map { it.name })
        assertEquals("API, blog, Shop", snapshot().failingNames)
        assertEquals("", snapshot().copy(failing = emptyList()).failingNames)
        assertEquals(1_000L, snapshot().failing[0].since)
        assertEquals(listOf("c2", "c1"), snapshot().failingWithoutIncident.map { it.uid })
    }

    @Test
    fun `opens the page that explains the status`() {
        val all = snapshot()
        assertEquals("/d/orgs/acme/checks?status=down,degraded,warning", all.page)
        assertEquals("/d/orgs/acme/checks/c3", all.copy(failing = all.failing.take(1)).page)
        assertEquals("/d/", all.copy(failing = emptyList()).page)
        assertEquals("/d/", all.copy(down = 0, degraded = 0).page)
    }

    @Test
    fun `reads what an older version stored`() {
        val old = JSONObject(snapshot().toJson()).apply { remove("failing") }.toString()
        assertEquals(snapshot().copy(failing = emptyList()), Snapshot.fromJson(old))
    }

    @Test
    fun `survives storage`() {
        assertEquals(snapshot(), Snapshot.fromJson(snapshot().toJson()))
        assertNull(Snapshot.fromJson(null))
        assertNull(Snapshot.fromJson("{}"))
    }
}
