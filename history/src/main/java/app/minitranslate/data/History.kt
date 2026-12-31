package app.minitranslate.data

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(
    val id: Long,
    val source: String,
    val target: String,
    val input: String,
    val output: String,
    val favorite: Boolean,
    val time: Long,
)

/**
 * История и избранное. Хранятся зашифрованными (см. [HistoryCipher]).
 * Все изменения идут через один последовательный поток ввода-вывода,
 * поэтому порядок записей сохраняется, а UI не ждёт шифрование.
 */
class HistoryStore(context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    private val io = Dispatchers.IO.limitedParallelism(1)

    private val state = MutableStateFlow<List<HistoryItem>>(emptyList())
    val items: StateFlow<List<HistoryItem>> = state.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    init {
        scope.launch(io) {
            // Старый вариант хранил историю открытым текстом: удаляем, ничего не переносим.
            prefs.edit { remove(KEY_PLAIN) }
            state.value = load()
        }
    }

    /** Добавляет перевод. Возвращает id записи или null, если история выключена. */
    fun add(source: String, target: String, input: String, output: String): Long? {
        if (!_enabled.value) return null
        val id = System.currentTimeMillis()
        mutate { list ->
            val existing = list.firstOrNull { it.source == source && it.target == target && it.input == input }
            val item = HistoryItem(id, source, target, input, output, existing?.favorite ?: false, id)
            (listOf(item) + list.filter { it !== existing }).take(MAX_ITEMS)
        }
        return id
    }

    fun toggleFavorite(id: Long) = mutate { list ->
        list.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
    }

    fun delete(id: Long) = mutate { list -> list.filterNot { it.id == id } }

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit { putBoolean(KEY_ENABLED, value) }
    }

    /** Полная очистка: записи и ключ шифрования. */
    fun clear() {
        scope.launch(io) {
            state.value = emptyList()
            prefs.edit { remove(KEY) }
            HistoryCipher.wipe()
        }
    }

    private fun mutate(transform: (List<HistoryItem>) -> List<HistoryItem>) {
        scope.launch(io) {
            val next = transform(state.value)
            state.value = next
            persist(next)
        }
    }

    private fun persist(list: List<HistoryItem>) {
        val arr = JSONArray()
        for (h in list) {
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("s", h.source)
                    .put("t", h.target)
                    .put("i", h.input)
                    .put("o", h.output)
                    .put("f", h.favorite)
                    .put("time", h.time),
            )
        }
        // Если шифрование недоступно, не сохраняем открытым текстом: запись останется только в памяти.
        val blob = runCatching { HistoryCipher.encrypt(arr.toString().toByteArray(Charsets.UTF_8)) }.getOrNull()
            ?: return
        prefs.edit { putString(KEY, Base64.encodeToString(blob, Base64.NO_WRAP)) }
    }

    private fun load(): List<HistoryItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val plain = HistoryCipher.decrypt(Base64.decode(raw, Base64.NO_WRAP)).toString(Charsets.UTF_8)
            val arr = JSONArray(plain)
            (0 until arr.length()).map { k ->
                val o = arr.getJSONObject(k)
                HistoryItem(
                    id = o.getLong("id"),
                    source = o.getString("s"),
                    target = o.getString("t"),
                    input = o.getString("i"),
                    output = o.getString("o"),
                    favorite = o.getBoolean("f"),
                    time = o.getLong("time"),
                )
            }
        } catch (e: Exception) {
            // Ключ утерян или данные повреждены: начинаем заново, не падаем.
            prefs.edit { remove(KEY) }
            emptyList()
        }
    }

    private companion object {
        const val KEY = "items_enc"
        const val KEY_PLAIN = "items"
        const val KEY_ENABLED = "enabled"
        const val MAX_ITEMS = 300
    }
}
