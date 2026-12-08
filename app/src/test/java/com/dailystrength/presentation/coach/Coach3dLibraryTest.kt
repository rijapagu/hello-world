package com.dailystrength.presentation.coach

import com.dailystrength.data.local.seed.ExerciseSeed
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Coach3dLibraryTest {

    @Test
    fun `every 3D clip maps to a real exercise and ships its asset`() {
        val ids = ExerciseSeed.exercises.map { it.id }.toSet()
        Coach3dLibrary.exerciseIds.forEach { id ->
            assertTrue(id in ids, "unknown exercise $id")
            val clip = Coach3dLibrary.clipFor(id)
            assertNotNull(clip)
            clip!!
            val file = File("src/main/assets/${clip.asset}")
            assertTrue(file.isFile, "missing asset ${clip.asset}")
            // glTF binary magic "glTF"
            assertEquals("glTF", file.inputStream().use { String(it.readNBytes(4)) })
        }
    }

    @Test
    fun `exercises without a clip fall back to the 2D coach`() {
        assertNull(Coach3dLibrary.clipFor("push_up"))
        assertNull(Coach3dLibrary.clipFor(null))
    }

    @Test
    fun `pull-up effort peaks at the top and is low in the hang`() {
        val clip = Coach3dLibrary.pullUp
        val hang = clip.effortAt(0f)
        val top = clip.effortAt(1.6f)
        val lowering = clip.effortAt(2.6f)
        assertTrue(top > lowering && lowering > hang, "hang=$hang lowering=$lowering top=$top")
        assertEquals(clip.effortAt(0.3f), clip.effortAt(0.3f + clip.durationSec), 1e-4f)
        for (i in 0..80) {
            val e = clip.effortAt(i * 0.05f)
            assertTrue(e in 0f..1f)
        }
    }
}
