package app.minitranslate.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrPlannerTest {
    private val all = setOf("rus", "eng", "deu", "kat")

    @Test
    fun translationLanguageAndEnglishAreUsed() {
        val codes = OcrPlanner.languages("ru", all, chosen = null).map { it.tessCode }
        assertEquals(listOf("rus", "eng"), codes)
    }

    @Test
    fun autoUsesAllInstalledInCatalogOrder() {
        val codes = OcrPlanner.languages("auto", all, chosen = null).map { it.tessCode }
        assertEquals(OcrCatalog.languages.map { it.tessCode }.filter { it in all }, codes)
    }

    @Test
    fun missingTranslationPackageFallsBackToAllInstalled() {
        val codes = OcrPlanner.languages("de", setOf("eng", "rus"), chosen = null).map { it.tessCode }
        assertEquals(listOf("rus", "eng"), codes)
    }

    @Test
    fun explicitChoiceUsesOnlyThatLanguage() {
        val codes = OcrPlanner.languages("ru", all, chosen = "deu").map { it.tessCode }
        assertEquals(listOf("deu"), codes)
    }

    @Test
    fun explicitChoiceNotInstalledGivesNothing() {
        assertTrue(OcrPlanner.languages("ru", setOf("rus"), chosen = "kat").isEmpty())
    }

    @Test
    fun nothingInstalledGivesNothing() {
        assertTrue(OcrPlanner.languages("auto", emptySet(), chosen = null).isEmpty())
    }
}
