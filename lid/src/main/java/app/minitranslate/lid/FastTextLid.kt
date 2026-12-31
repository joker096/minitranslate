package app.minitranslate.lid

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln

/** Один результат определения языка: код fastText без префикса `__label__`, вероятность 0..1. */
data class LangScore(val code: String, val prob: Double)

/**
 * Чистый Kotlin-инференс модели fastText (формат v12) для `lid.176.ftz`.
 *
 * Повторяет fastText v0.9.2 и проверен против эталонной реализации
 * (`tools/lid_reference.py`, которая сверена с официальным fastText):
 *  - входные векторы: квантованная матрица (PQ + нормы), `QuantMatrix::addRowToVector`;
 *  - выход: иерархический softmax по дереву Хаффмана, построенному по частотам меток
 *    (`HierarchicalSoftmaxLoss`), `loss = hs`;
 *  - признаки: слова + подслова (n-граммы 2..4 байта UTF-8) через `Dictionary::getLine`
 *    и `computeSubwords`, плюс токен конца строки `</s>`.
 *
 * Не зависит от Android, поэтому тестируется обычным JVM-тестом.
 */
class FastTextLid private constructor(
    private val dim: Int,
    private val minn: Int,
    private val maxn: Int,
    private val bucket: Int,
    private val nwords: Int,
    private val wordIds: Map<String, Int>,
    private val labels: Array<String>,
    private val pruneKeys: IntArray,
    private val pruneVals: IntArray,
    private val input: QuantInput,
    private val outRows: Int,
    private val outData: FloatArray,
    private val left: IntArray,
    private val right: IntArray,
) {
    /** Вероятности всех языков, отсортированные по убыванию; обрезано до [k]. */
    fun predict(text: String, k: Int = 3, eol: Boolean = true): List<LangScore> {
        val ids = features(text.toByteArray(Charsets.UTF_8), eol)
        val hidden = DoubleArray(dim)
        for (id in ids) if (id < input.rows) input.addRow(hidden, id)
        if (ids.isNotEmpty()) {
            val inv = 1.0 / ids.size
            for (j in hidden.indices) hidden[j] *= inv
        }
        val probs = leafProbabilities(hidden)
        return probs.indices
            .map { LangScore(labels[it], probs[it]) }
            .sortedByDescending { it.prob }
            .take(k)
    }

    /** Код самого вероятного языка или null, если текст пуст/без признаков. */
    fun detectTop(text: String): LangScore? =
        if (text.isBlank()) null else predict(text, k = 1).firstOrNull()

    // ----- признаки ---------------------------------------------------------

    private fun features(line: ByteArray, eol: Boolean): MutableList<Int> {
        val out = ArrayList<Int>()
        var start = -1
        for (p in 0..line.size) {
            val isWs = p == line.size || line[p].toInt().let {
                it == 0x20 || it == 0x0A || it == 0x0D || it == 0x09 || it == 0x0B || it == 0x0C || it == 0
            }
            if (isWs) {
                if (start >= 0) {
                    addToken(line.copyOfRange(start, p), out)
                    start = -1
                }
            } else if (start < 0) {
                start = p
            }
        }
        if (eol) out.add(0) // перевод строки = токен </s>, строка 0 матрицы слов
        return out
    }

    private fun addToken(tok: ByteArray, out: MutableList<Int>) {
        val wid = wordIds[String(tok, Charsets.UTF_8)] ?: -1
        if (wid >= nwords) return // метки не являются признаками
        if (wid >= 0) out.add(wid)
        val w = ByteArray(tok.size + 2)
        w[0] = '<'.code.toByte()
        tok.copyInto(w, 1)
        w[w.size - 1] = '>'.code.toByte()
        computeSubwords(w, out)
    }

    private fun computeSubwords(w: ByteArray, out: MutableList<Int>) {
        val n = w.size
        for (i in 0 until n) {
            if ((w[i].toInt() and 0xC0) == 0x80) continue
            var j = i
            var cnt = 1
            while (j < n && cnt <= maxn) {
                j++
                while (j < n && (w[j].toInt() and 0xC0) == 0x80) j++
                if (cnt >= minn && !(cnt == 1 && (i == 0 || j == n))) {
                    pushHash(out, hashIndex(w, i, j))
                }
                cnt++
            }
        }
    }

    /** FNV-1a над байтами со знаком (int8_t), 32-битная арифметика. */
    private fun hashIndex(w: ByteArray, from: Int, to: Int): Int {
        var h = -2128831035 // 2166136261 как Int
        for (i in from until to) h = (h xor w[i].toInt()) * 16777619
        return ((h.toLong() and 0xffffffffL) % bucket).toInt()
    }

    private fun pushHash(out: MutableList<Int>, bucketId: Int) {
        if (pruneKeys.isEmpty()) return
        val idx = pruneKeys.binarySearch(bucketId)
        if (idx >= 0) out.add(nwords + pruneVals[idx])
    }

    // ----- выход: иерархический softmax ------------------------------------

    private fun leafProbabilities(hidden: DoubleArray): DoubleArray {
        val osz = labels.size
        val out = DoubleArray(osz)
        fun dfs(node: Int, score: Double) {
            if (left[node] == -1 && right[node] == -1) {
                out[node] = exp(score)
                return
            }
            var f = outputDot(hidden, node - osz)
            f = 1.0 / (1.0 + exp(-f))
            dfs(left[node], score + stdLog(1.0 - f))
            dfs(right[node], score + stdLog(f))
        }
        dfs(2 * osz - 2, 0.0)
        return out
    }

    private fun outputDot(hidden: DoubleArray, row: Int): Double {
        var s = 0.0
        val base = row * dim
        for (j in 0 until dim) s += outData[base + j].toDouble() * hidden[j]
        return s
    }

    /** Загрузка: 12 int32 Args, double t, словарь, карта прунинга, квантованный вход, плотный выход. */
    companion object {
        private const val MAGIC = 793712314
        private const val BIG_COUNT = 1_000_000_000_000_000L

        fun load(bytes: ByteArray): FastTextLid {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == MAGIC) { "не fastText" }
            val version = b.int
            require(version == 12) { "поддерживается только формат v12, а не $version" }
            val dim = b.int
            b.int; b.int; b.int // ws, epoch, minCount
            b.int; b.int // neg, wordNgrams
            val loss = b.int
            require(loss == 1) { "поддерживается только hierarchical softmax (loss=1), а не $loss" }
            b.int // model
            val bucket = b.int
            val minn = b.int
            val maxn = b.int
            b.int // lrUpdateRate
            b.double // t
            val size = b.int
            val nwords = b.int
            val nlabels = b.int
            b.long // ntokens
            val pruneSize = b.long.toInt()

            val words = ArrayList<String>(size)
            val counts = LongArray(size)
            for (i in 0 until size) {
                val start = b.position()
                var end = start
                while (bytes[end].toInt() != 0) end++
                words.add(String(bytes, start, end - start, Charsets.UTF_8))
                b.position(end + 1)
                counts[i] = b.long
                b.get() // entry_type
            }
            val wordIds = HashMap<String, Int>(size * 2)
            words.forEachIndexed { i, w -> wordIds[w] = i }

            val pk = IntArray(pruneSize)
            val pv = IntArray(pruneSize)
            for (i in 0 until pruneSize) {
                pk[i] = b.int
                pv[i] = b.int
            }
            // сортировка по ключу для бинарного поиска
            val order = (0 until pruneSize).sortedBy { pk[it] }
            val pruneKeys = IntArray(pruneSize) { pk[order[it]] }
            val pruneVals = IntArray(pruneSize) { pv[order[it]] }

            val quantInput = b.get().toInt() != 0
            require(quantInput) { "поддерживается только квантованный вход (quant_input)" }
            val input = readQuantMatrix(b)

            val qout = b.get().toInt() != 0
            require(!qout) { "квантованный выход не поддерживается" }
            val outRows = b.long.toInt()
            val outCols = b.long.toInt()
            require(outCols == dim) { "размерность выхода не совпадает" }
            val outData = FloatArray(outRows * outCols) { b.float }

            val labelCounts = LongArray(nlabels) { counts[nwords + it] }
            val (left, right) = buildTree(labelCounts)
            val labels = Array(nlabels) { words[nwords + it].removePrefix("__label__") }

            return FastTextLid(
                dim = dim, minn = minn, maxn = maxn, bucket = bucket, nwords = nwords,
                wordIds = wordIds, labels = labels, pruneKeys = pruneKeys, pruneVals = pruneVals,
                input = input, outRows = outRows, outData = outData, left = left, right = right,
            )
        }

        private fun readQuantMatrix(b: ByteBuffer): QuantInput {
            val qnorm = b.get().toInt() != 0
            val rows = b.long.toInt()
            b.long // n (= dim)
            val codesize = b.int
            val codes = ByteArray(codesize).also { b.get(it) }
            val pq = readProductQuantizer(b)
            val normCodes: ByteArray?
            val npq: ProductQuant?
            if (qnorm) {
                normCodes = ByteArray(rows).also { b.get(it) }
                npq = readProductQuantizer(b)
            } else {
                normCodes = null
                npq = null
            }
            return QuantInput(rows, qnorm, normCodes, codes, pq, npq)
        }

        private fun readProductQuantizer(b: ByteBuffer): ProductQuant {
            val dim = b.int
            val nsubq = b.int
            val dsub = b.int
            val lastdsub = b.int
            val cent = FloatArray(dim * 256) { b.float }
            return ProductQuant(nsubq, dsub, lastdsub, cent)
        }

        /** Дерево Хаффмана, как `HierarchicalSoftmaxLoss::buildTree`; возвращает (left, right). */
        private fun buildTree(counts: LongArray): Pair<IntArray, IntArray> {
            val osz = counts.size
            val n = 2 * osz - 1
            val left = IntArray(n) { -1 }
            val right = IntArray(n) { -1 }
            val cnt = LongArray(n) { BIG_COUNT }
            for (i in 0 until osz) cnt[i] = counts[i]
            var leaf = osz - 1
            var node = osz
            for (i in osz until n) {
                val mini = IntArray(2)
                for (j in 0..1) {
                    if (leaf >= 0 && cnt[leaf] < cnt[node]) {
                        mini[j] = leaf
                        leaf--
                    } else {
                        mini[j] = node
                        node++
                    }
                }
                left[i] = mini[0]
                right[i] = mini[1]
                cnt[i] = cnt[mini[0]] + cnt[mini[1]]
            }
            return left to right
        }

        private fun stdLog(x: Double): Double = ln(x + 1e-5)
    }
}

/** Произведение квантователей: `offset(m, code)` даёт позицию центроида подпространства m. */
internal class ProductQuant(
    val nsubq: Int,
    val dsub: Int,
    val lastdsub: Int,
    val cent: FloatArray,
) {
    fun offset(m: Int, code: Int): Int =
        if (m == nsubq - 1) m * 256 * dsub + code * lastdsub else (m * 256 + code) * dsub
}

/** Квантованная входная матрица: `addRow` прибавляет строку `row` к вектору (QuantMatrix::addRowToVector). */
internal class QuantInput(
    val rows: Int,
    private val qnorm: Boolean,
    private val normCodes: ByteArray?,
    private val codes: ByteArray,
    private val pq: ProductQuant,
    private val npq: ProductQuant?,
) {
    fun addRow(hidden: DoubleArray, row: Int) {
        val norm = if (qnorm && npq != null && normCodes != null) {
            npq.cent[npq.offset(0, normCodes[row].toInt() and 0xff)].toDouble()
        } else {
            1.0
        }
        val base = row * pq.nsubq
        for (m in 0 until pq.nsubq) {
            val code = codes[base + m].toInt() and 0xff
            val off = pq.offset(m, code)
            val d = if (m == pq.nsubq - 1) pq.lastdsub else pq.dsub
            val hoff = m * pq.dsub
            for (j in 0 until d) hidden[hoff + j] += pq.cent[off + j].toDouble() * norm
        }
    }
}
