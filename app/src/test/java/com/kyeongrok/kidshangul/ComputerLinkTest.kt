package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComputerLinkTest {
    @Test
    fun readsDiscoveryReply() {
        assertEquals(LegoComputer("DESKTOP-1", "192.168.0.5:47810"), ComputerLink.parseReply("TEH-LEGO 47810 DESKTOP-1", "192.168.0.5"))
        assertEquals(LegoComputer("192.168.0.5", "192.168.0.5:47810"), ComputerLink.parseReply("TEH-LEGO 47810", "192.168.0.5"))
        assertNull(ComputerLink.parseReply("HELLO 1 2", "192.168.0.5"))
    }

    @Test
    fun addsDefaultPort() {
        assertEquals("192.168.0.5:47810", ComputerLink.normalize(" 192.168.0.5 "))
        assertEquals("192.168.0.5:1234", ComputerLink.normalize("http://192.168.0.5:1234/"))
        assertEquals("", ComputerLink.normalize("  "))
    }
}
