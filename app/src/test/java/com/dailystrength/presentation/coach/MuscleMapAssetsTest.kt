package com.dailystrength.presentation.coach

import com.dailystrength.domain.model.MuscleGroup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MuscleMapAssetsTest {

    @Test
    fun `every muscle group has a front and back mask`() {
        MuscleGroup.entries.filter { it != MuscleGroup.FULL_BODY }.forEach { group ->
            assertNotNull(MuscleMapAssets.mask(group, front = true), "$group front")
            assertNotNull(MuscleMapAssets.mask(group, front = false), "$group back")
            listOf("front", "back").forEach { view ->
                val png = File("src/main/res/drawable-nodpi/map_${group.name.lowercase()}_$view.png")
                assertTrue(png.isFile, "missing ${png.name}")
            }
        }
        assertNull(MuscleMapAssets.mask(MuscleGroup.FULL_BODY, front = true))
        assertEquals(MuscleGroup.entries.size - 1, MuscleMapAssets.drawn.size)
    }

    @Test
    fun `hologram material ships with the app`() {
        val mat = File("src/main/assets/materials/holo.filamat")
        assertTrue(mat.isFile && mat.length() > 1000, "holo.filamat missing")
    }
}
