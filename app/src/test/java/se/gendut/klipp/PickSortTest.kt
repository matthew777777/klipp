package se.gendut.klipp

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "sv")
class PickSortTest {
    private fun v(name: String, time: Long, ms: Long, bytes: Long) =
        VideoLibrary.Video(Uri.parse("content://media/$name"), name, ms, 1920, 1080, time, "Camera", bytes = bytes)

    @Test fun eachSortOrdersTheCards() {
        val l = listOf(v("b.mp4", 2, 30_000, 500), v("A.mp4", 3, 10_000, 900), v("c.mp4", 1, 60_000, 100))
        // Klipp Lab: its own sort (PickSort17u, the picker and the RAW tab) in place of Klipp's PickSort
        fun names(s: PickSort17u) = PickSort17u.videos(l, s).map { it.name }
        assertEquals(listOf("A.mp4", "b.mp4", "c.mp4"), names(PickSort17u.NEWEST))
        assertEquals(listOf("c.mp4", "b.mp4", "A.mp4"), names(PickSort17u.OLDEST))
        assertEquals(listOf("A.mp4", "b.mp4", "c.mp4"), names(PickSort17u.NAME))
        assertEquals(listOf("c.mp4", "b.mp4", "A.mp4"), names(PickSort17u.LONGEST))
        assertEquals(listOf("A.mp4", "b.mp4", "c.mp4"), names(PickSort17u.LARGEST))
    }
}
