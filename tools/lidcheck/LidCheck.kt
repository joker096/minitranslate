import app.minitranslate.lid.FastTextLid
import java.io.File
import kotlin.math.abs

// Dev-only JVM check: compares the Kotlin port with the official fastText output (lid_expected.tsv).
fun main(args: Array<String>) {
    val model = FastTextLid.load(File(args[0]).readBytes())
    var failures = 0
    var maxDiff = 0.0
    val cases = File(args[1]).readLines(Charsets.UTF_8).filter { it.isNotBlank() }
    for (line in cases) {
        val cells = line.split("\t")
        val text = cells[0]
        val expected = cells.drop(1).map { it.substringBefore(':') to it.substringAfter(':').toDouble() }
        val got = model.predict(text, k = expected.size)
        val top1Ok = got.first().code == expected.first().first
        val diff = expected.indices.maxOf { abs(got[it].prob - expected[it].second) }
        maxDiff = maxOf(maxDiff, diff)
        if (!top1Ok || diff > 1e-4) {
            failures++
            println("MISMATCH '$text': got=${got.map { it.code to it.prob }} want=$expected")
        }
    }
    println("cases=${cases.size} failures=$failures maxProbDiff=$maxDiff")
    if (failures > 0) kotlin.system.exitProcess(1)
}
