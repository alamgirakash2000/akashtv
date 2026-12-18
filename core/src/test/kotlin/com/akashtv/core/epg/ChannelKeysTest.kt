package com.akashtv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelKeysTest {
    @Test fun numberedChannelsKeepTheirNumber() {
        // The real case: Sport TV 1 to 4 all took the guide of "SPORT TV+ HD".
        assertEquals("sport1", ChannelKeys.key("Sport TV 1"))
        assertEquals("sport1", ChannelKeys.key("SPORT TV1 HD"))
        assertEquals("sport", ChannelKeys.key("SPORT TV+ HD"))
        assertFalse(ChannelKeys.sameNumbers("Sport TV 1", "SPORT TV+ HD"))
        assertFalse(ChannelKeys.sameNumbers("Sport TV 1", "Sport TV 2"))
        assertTrue(ChannelKeys.sameNumbers("Sport TV 2", "SPORT TV2 HD"))
        assertTrue(ChannelKeys.sameNumbers("Star Sports Select 1 HD", "Star Sports Select 1"))
        assertTrue(ChannelKeys.sameNumbers("Somoy TV", "SOMOY TV HD"))
    }
}
