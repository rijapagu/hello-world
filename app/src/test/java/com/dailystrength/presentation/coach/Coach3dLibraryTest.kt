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
        val clip = Coach3dLibrary.pullUpWide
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

    @Test
    fun `every pull-bar exercise has a 3D clip`() {
        val bar = setOf(
            "wide_pullup", "chin_up", "assisted_pullup", "band_assisted_pullup", "negative_pullup",
            "scapular_pullup", "dead_hang", "active_hang", "commando_pullup",
        )
        assertEquals(bar, Coach3dLibrary.exerciseIds)
    }

    @Test
    fun `effort curves span the whole loop in order and stay within 0 to 1`() {
        Coach3dLibrary.clips.forEach { clip ->
            val times = clip.effortKeys.map { it.first }
            assertEquals(0f, times.first(), clip.asset)
            assertEquals(clip.durationSec, times.last(), 1e-4f, clip.asset)
            assertEquals(times.sorted(), times, clip.asset)
            assertTrue(clip.effortKeys.all { it.second in 0f..1f }, clip.asset)
        }
    }
}
