package app.minitranslate.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceModelStoreTest {
    private val dir = "vosk-model-small-ru-0.22"

    @Test
    fun keepsFilesInsideModelDirectory() {
        assertEquals("am/final.mdl", VoiceModelStore.safeRelativePath("$dir/am/final.mdl", dir))
        assertEquals("conf", VoiceModelStore.safeRelativePath("$dir/conf/", dir))
    }

    @Test
    fun skipsTopLevelEntryAndDirectoryItself() {
        assertNull(VoiceModelStore.safeRelativePath("$dir/", dir))
        assertNull(VoiceModelStore.safeRelativePath("README.txt", dir))
    }

    @Test
    fun rejectsTraversalAndAbsolutePaths() {
        assertNull(VoiceModelStore.safeRelativePath("$dir/../../evil.sh", dir))
        assertNull(VoiceModelStore.safeRelativePath("/etc/passwd", dir))
        assertNull(VoiceModelStore.safeRelativePath("$dir\\..\\..\\evil", dir))
        assertNull(VoiceModelStore.safeRelativePath("other-model/am/final.mdl", dir))
    }

    @Test
    fun catalogHasUniqueLanguagesAndHashes() {
        val models = VoiceCatalog.models
        assertEquals(models.size, models.map { it.lang }.toSet().size)
        assertEquals(models.size, models.map { it.dirName }.toSet().size)
        models.forEach { assertEquals(64, it.sha256.length) }
        assertEquals(true, models.all { it.url.startsWith("https://") })
    }
}
