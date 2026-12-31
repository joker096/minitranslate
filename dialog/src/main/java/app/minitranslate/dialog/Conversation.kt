package app.minitranslate.dialog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/** Собеседник. Каждый пишет на своём языке. */
enum class Party {
    First, Second;

    val other: Party get() = if (this == First) Second else First
}

/**
 * Реплика. Пока перевод идёт, [translation] и [error] пустые.
 * Языки фиксируются в момент отправки: смена языков в диалоге не меняет уже отправленные реплики.
 */
data class Turn(
    val id: Long,
    val party: Party,
    val text: String,
    val sourceLang: String,
    val targetLang: String,
    val translation: String? = null,
    val error: String? = null,
) {
    val pending: Boolean get() = translation == null && error == null
}

/**
 * Режим диалога: реплика от одного собеседника переводится на язык другого.
 * [translate] получает (текст, код источника, код цели). Android здесь не нужен.
 */
class Conversation(
    first: String,
    second: String,
    private val translate: suspend (text: String, source: String, target: String) -> String,
) {
    private val _first = MutableStateFlow(first)
    val first: StateFlow<String> = _first.asStateFlow()

    private val _second = MutableStateFlow(second)
    val second: StateFlow<String> = _second.asStateFlow()

    private val _turns = MutableStateFlow<List<Turn>>(emptyList())
    val turns: StateFlow<List<Turn>> = _turns.asStateFlow()

    private val ids = AtomicLong(0)

    fun language(party: Party): String = if (party == Party.First) _first.value else _second.value

    fun setLanguage(party: Party, code: String) {
        if (party == Party.First) _first.value = code else _second.value = code
    }

    /** Меняет языки местами. Уже отправленные реплики не меняются. */
    fun swapLanguages() {
        val f = _first.value
        _first.value = _second.value
        _second.value = f
    }

    fun clear() {
        _turns.value = emptyList()
    }

    /**
     * Добавляет реплику от [party] и переводит её на язык собеседника.
     * Ошибка перевода сохраняется в реплике. Отмена корутины пробрасывается наружу.
     */
    suspend fun say(party: Party, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val turn = Turn(
            id = ids.incrementAndGet(),
            party = party,
            text = clean,
            sourceLang = language(party),
            targetLang = language(party.other),
        )
        _turns.update { it + turn }
        try {
            val result = translate(clean, turn.sourceLang, turn.targetLang)
            replace(turn.id) { it.copy(translation = result) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            replace(turn.id) { it.copy(error = e.message ?: e::class.java.simpleName) }
        }
    }

    private fun replace(id: Long, change: (Turn) -> Turn) {
        _turns.update { list -> list.map { if (it.id == id) change(it) else it } }
    }
}
