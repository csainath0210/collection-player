package dev.sai.collectionplayer.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitlesTest {
    @Test fun emojiTagsAndMentionsAreDropped() =
        assertEquals("Raag gaud malhar", titleFrom("Raag gaud malhar 🪴🌱⛈️ #raag @someone"))

    @Test fun prefixesAndTrailingSentencesAreDropped() {
        assertEquals("Yaman practice", titleFrom("[DAY 07/31 • SARGAM] Yaman practice. More soon"))
        assertEquals("TULASI", titleFrom("TULASI |  @a_b"))
        assertEquals("Mr. Blue Sky", titleFrom("Mr. Blue Sky"))
    }

    @Test fun linesWithoutWordsAreSkipped() {
        assertEquals("A cover", titleFrom("✨✨\n\nA cover"))
        assertNull(titleFrom("🔥 #music"))
    }
}
