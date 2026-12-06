package com.ironpulse.app

import com.ironpulse.app.data.MotivationLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotivationLibraryTest {

    private val allowedAuthors = setOf(
        "Musonius Rufus",
        "Epictetus",
        "Seneca",
        "Marcus Aurelius",
        "Socrates (via Xenophon)",
        "Ibn Qayyim al-Jawziyya",
        "Imam al-Ghazali",
        "Umar ibn al-Khattab",
        "Ibn Sina (Avicenna)",
        "Imam Ali",
        "Arnold Schwarzenegger",
        "Dorian Yates",
        "Mike Mentzer",
        "Pavel Tsatsouline",
        "Dan John",
    )

    @Test
    fun curatedQuotes_hasExactly100UniqueEntriesUnder25Words() {
        val quotes = MotivationLibrary.curatedQuotes
        assertEquals("Expected exactly 100 curated quotes", 100, quotes.size)

        val seen = mutableSetOf<String>()
        quotes.forEachIndexed { idx, q ->
            assertTrue("Quote #${idx + 1} author '${q.author}' not in allowed pool", q.author in allowedAuthors)
            assertTrue("Quote #${idx + 1} missing primary source", q.source.isNotBlank())
            val wordCount = q.text.replace("—", " ").replace("–", " ").trim().split(Regex("\\s+")).size
            assertTrue("Quote #${idx + 1} has $wordCount words (must be < 25): ${q.text}", wordCount < 25)
            val norm = q.text.lowercase().replace(Regex("\\W+"), "")
            assertTrue("Duplicate quote detected at #${idx + 1}: ${q.text}", seen.add(norm))
        }
    }

    @Test
    fun curatedQuotes_coversAll15AuthorsAndAll3Categories() {
        val authors = MotivationLibrary.curatedQuotes.map { it.author }.toSet()
        assertEquals(allowedAuthors, authors)

        val categories = MotivationLibrary.curatedQuotes.map { it.category }.toSet()
        assertEquals(
            setOf(
                "Classical Stoics & Philosophers",
                "Islamic Scholars & Historical Figures",
                "Strength & Conditioning Pioneers",
            ),
            categories,
        )
    }

    @Test
    fun quoteForToday_handlesOffsetsSafely() {
        val q0 = MotivationLibrary.curatedQuoteForToday(0)
        val qNeg = MotivationLibrary.curatedQuoteForToday(-250)
        val qBig = MotivationLibrary.curatedQuoteForToday(999)
        assertTrue(q0.text.isNotBlank())
        assertTrue(qNeg.text.isNotBlank())
        assertTrue(qBig.text.isNotBlank())
    }
}
