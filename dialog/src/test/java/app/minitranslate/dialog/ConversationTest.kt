package app.minitranslate.dialog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTest {
    private val calls = mutableListOf<Triple<String, String, String>>()

    private fun conversation(fail: Set<String> = emptySet()) = Conversation("ru", "en") { text, src, tgt ->
        calls += Triple(text, src, tgt)
        if (text in fail) throw IllegalStateException("нет пакетов $src → $tgt")
        "[$tgt] $text"
    }

    @Test
    fun firstPartyTranslatesToSecondLanguage() = runBlocking {
        val c = conversation()
        c.say(Party.First, "  Привет  ")
        assertEquals(listOf(Triple("Привет", "ru", "en")), calls)
        val t = c.turns.value.single()
        assertEquals("Привет", t.text)
        assertEquals("[en] Привет", t.translation)
        assertEquals(Party.First, t.party)
        assertFalse(t.pending)
    }

    @Test
    fun secondPartyTranslatesBack() = runBlocking {
        val c = conversation()
        c.say(Party.Second, "Hello")
        assertEquals(Triple("Hello", "en", "ru"), calls.single())
    }

    @Test
    fun errorIsStoredInTurnAndNotThrown() = runBlocking {
        val c = conversation(fail = setOf("Hi"))
        c.say(Party.Second, "Hi")
        val t = c.turns.value.single()
        assertNull(t.translation)
        assertEquals("нет пакетов en → ru", t.error)
        assertFalse(t.pending)
    }

    @Test
    fun emptyTextIsIgnored() = runBlocking {
        val c = conversation()
        c.say(Party.First, "   ")
        assertTrue(c.turns.value.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test
    fun swapAffectsOnlyNewTurns() = runBlocking {
        val c = conversation()
        c.say(Party.First, "Привет")
        c.swapLanguages()
        c.say(Party.First, "Hello")
        val (old, new) = c.turns.value
        assertEquals("ru", old.sourceLang)
        assertEquals("en", old.targetLang)
        assertEquals("en", new.sourceLang)
        assertEquals("ru", new.targetLang)
        assertEquals(Triple("Hello", "en", "ru"), calls.last())
    }

    @Test
    fun clearRemovesAllTurns() = runBlocking {
        val c = conversation()
        c.say(Party.First, "a")
        c.clear()
        assertTrue(c.turns.value.isEmpty())
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotSwallowed() {
        runBlocking {
            Conversation("ru", "en") { _, _, _ -> throw CancellationException("отмена") }
                .say(Party.First, "x")
        }
    }
}
