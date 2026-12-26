package mods.eln

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ElnProfilerTest {
    @Test fun advancedMarkerEnablesBaseAndAggregatesOnlyActiveWindows() {
        val dir = Files.createTempDirectory("eln-advanced").toFile()
        try {
            val w = ElnProfiler.Window("client", listOf("render"), emptyList(), dir)
            val marker = dir.resolve("eln-profile-advanced.on")
            marker.createNewFile()
            w.begin(0)
            w.sample("drawNs", 7)
            w.begin(20_000_000)
            w.sample("drawNs", 5)
            w.begin(1_000_000_000)
            marker.delete()
            dir.resolve("eln-profile.on").createNewFile()
            w.begin(2_000_000_000)
            assertFalse(w.advanced)
            w.sample("drawNs", 42)
            w.begin(3_000_000_000)
            val rows = dir.resolve("eln-profile-client-advanced.csv").readLines()
            assertEquals("1000000000,2,drawNs,2,12,7", rows.single { ",drawNs," in it }.substringAfter(','))
            assertEquals(2, rows.count { ",p99Ns," in it })
            assertEquals("1,980000000,980000000", rows.first { ",p99Ns," in it }.substringAfter(",p99Ns,"))
            assertEquals(4, dir.resolve("eln-profile-client.csv").readLines().size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun separatesTypesSharingRendererAndResetsBetweenWindows() {
        val dir = Files.createTempDirectory("eln-block-test").toFile()
        try {
            val w = ElnProfiler.Window("client", listOf("render"), emptyList(), dir)
            val a = Any()
            val b = Any()
            w.recordDraw(a, "six", 1, "ignored", this, 100)
            dir.resolve("eln-profile.on").createNewFile()
            w.begin(0)
            w.recordDraw(a, "six", 1, "A,B", this, 15)
            w.recordDraw(b, "transparent", 1, "C", this, 10)
            w.begin(500_000_000)
            w.recordDraw(a, "six", 1, "A,B", this, 20)
            w.begin(1_000_000_000)
            w.recordDraw(b, "transparent", 1, "C", this, 5)
            w.begin(2_000_000_000)
            val rows = dir.resolve("eln-profile-blocks.csv").readLines()
            val epoch = dir.resolve("eln-profile-client.csv").readLines()[1].substringBefore(',')
            assertEquals(4, rows.size)
            assertEquals("$epoch,1000000000,2,six,1,\"A,B\",${javaClass.name},2,35,20", rows[1])
            assertEquals("$epoch,1000000000,2,transparent,1,\"C\",${javaClass.name},1,10,10", rows[2])
            assertEquals("1,5,5", rows[3].substringAfterLast(javaClass.name + ","))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun recordsOnlyEnabledWindows() {
        val dir = Files.createTempDirectory("eln-profile-test").toFile()
        try {
            val window = ElnProfiler.Window("test", listOf("tick"), listOf("solve"), dir)
            val marker = dir.resolve("eln-profile.on")
            val csv = dir.resolve("eln-profile-test.csv")
            window.begin(0L)
            window.count(0)
            assertFalse(csv.exists())
            marker.createNewFile()
            window.begin(1_000_000_000L)
            window.count(0, 7)
            window.addTime(0, 25L)
            window.begin(1_400_000_000L)
            window.begin(2_000_000_000L)
            marker.delete()
            window.begin(3_000_000_000L)
            assertFalse(window.active)
            window.begin(4_000_000_000L)
            val lines = csv.readLines()
            assertEquals(3, lines.size)
            assertEquals("1000000000,2,400000000,600000000,600000000,1,25,7", lines[1].substringAfter(','))
            assertEquals("0,0,0", lines[2].split(',').takeLast(3).joinToString(","))
        } finally {
            dir.deleteRecursively()
        }
    }
}
