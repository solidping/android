package io.solidping.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MenuMessageTest {
    @Test
    fun `the messages of the dashboard are known, the others ignored`() {
        assertEquals(MenuMessage.SHOWN, MenuMessage.parse("menu-shown"))
        assertEquals(MenuMessage.HIDDEN, MenuMessage.parse("menu-hidden"))
        assertEquals(MenuMessage.OPEN_SETTINGS, MenuMessage.parse("open-settings"))
        assertNull(MenuMessage.parse("open-camera"))
        assertNull(MenuMessage.parse(null))
    }
}
