package com.myassistant.agent

import org.junit.Assert.*
import org.junit.Test

class YtCommandTest {
    @Test fun findsSongInAnyWordOrder() {
        val want = YtCommand.Play("ve mahi", "youtube", true)
        assertEquals(want, YtCommand.parse("YouTube par ve mahi song play krofull screen par"))
        assertEquals(want, YtCommand.parse("YouTube par song Full screen par Ve Mahi"))
    }

    @Test fun leavesQuestionsAlone() {
        assertNull(YtCommand.parse("youtube web ka structure"))
        assertNull(YtCommand.parse("youtube par cricket search karo"))
    }

    @Test fun understandsReplay() {
        assertTrue(YtCommand.isReplay("dobara chalao"))
        assertFalse(YtCommand.isReplay("play karo"))
    }
}
