package com.example

import com.example.data.engines.AutoPilotRule
import com.example.data.engines.AutoPilotRulesEngine
import com.example.data.engines.CsvParser
import com.example.data.engines.DiffType
import com.example.data.engines.FileSplitterAndShredder
import com.example.data.engines.FolderSyncEngine
import com.example.data.engines.PdfPageRangeParser
import com.example.data.engines.SyncStatus
import com.example.data.engines.TextDiffEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

class ProEnginesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun textDiffDetectsAdditionsAndRemovals() {
        val left = listOf("alpha", "beta", "gamma", "delta")
        val right = listOf("alpha", "beta-edited", "gamma", "delta", "epsilon")
        val diff = TextDiffEngine.diffLines(left, right)

        assertEquals(2, diff.addedCount)
        assertEquals(1, diff.removedCount)
        assertTrue(diff.changeIndices.isNotEmpty())
        assertTrue(diff.lines.any { it.type == DiffType.REMOVED && it.text == "beta" })
        assertTrue(diff.lines.any { it.type == DiffType.ADDED && it.text == "beta-edited" })
        assertTrue(diff.lines.any { it.type == DiffType.ADDED && it.text == "epsilon" })
    }

    @Test
    fun fileSplitterRejoinsIdenticalBytesAndShredDeletes() {
        val src = tempFolder.newFile("big.bin")
        val payload = ByteArray(10_500)
        Random(42L).nextBytes(payload)
        src.writeBytes(payload)

        val splitDir = tempFolder.newFolder("parts")
        val split = FileSplitterAndShredder.splitFile(src, chunkSizeBytes = 2048L, outputDir = splitDir)
        assertEquals(6, split.parts.size)

        val rejoinDir = tempFolder.newFolder("rejoined")
        val rejoined = FileSplitterAndShredder.rejoinParts(
            firstPart = split.parts.first(),
            outputDir = rejoinDir,
            expectedSha256 = split.originalSha256
        )
        assertEquals(split.originalSha256, rejoined.sha256)
        assertTrue(payload.contentEquals(rejoined.outputFile.readBytes()))

        val shredded = FileSplitterAndShredder.shredFile(src)
        assertTrue(shredded)
        assertFalse(src.exists())
    }

    @Test
    fun pdfPageRangeParserHandlesRangesDuplicatesAndBounds() {
        assertEquals(listOf(0, 1, 2, 4, 7, 8, 9), PdfPageRangeParser.parseZeroBased("1-3, 5, 8-10, 2, 99", 10))
        assertEquals(listOf(0, 1, 2), PdfPageRangeParser.parseZeroBased("", 3))
        assertEquals(listOf(2, 3, 4), PdfPageRangeParser.parseZeroBased("5-3", 6))
        assertTrue(PdfPageRangeParser.parseZeroBased("1-3", 0).isEmpty())
    }

    @Test
    fun csvParserSupportsQuotedCommasEscapedQuotesAndTsv() {
        val raw = "\"Doe, John\",\"He said \"\"hi\"\"\",42"
        val cells = CsvParser.parseLine(raw, ',')
        assertEquals(listOf("Doe, John", "He said \"hi\"", "42"), cells)
        assertEquals('\t', CsvParser.delimiterForFile("report.TSV"))
        assertEquals(',', CsvParser.delimiterForFile("data.csv"))
    }

    @Test
    fun autoPilotDryRunExecuteAndUndoRoundTrip() {
        val srcDir = tempFolder.newFolder("downloads")
        val dstDir = File(tempFolder.root, "sorted_apks")
        val apkFile = File(srcDir, "game.apk").apply { writeText("apk-data") }
        val txtFile = File(srcDir, "notes.txt").apply { writeText("keep") }

        val rule = AutoPilotRule(
            name = "Sort APKs",
            sourceDir = srcDir.absolutePath,
            targetDir = dstDir.absolutePath,
            extensionFilter = "apk",
            minAgeDays = 0
        )

        val dryRun = AutoPilotRulesEngine.buildDryRun(listOf(rule))
        assertEquals(1, dryRun.size)
        assertEquals("game.apk", dryRun.first().fileName)

        val applied = AutoPilotRulesEngine.execute(dryRun)
        assertEquals(1, applied.size)
        assertFalse(apkFile.exists())
        assertTrue(File(dstDir, "game.apk").exists())
        assertTrue(txtFile.exists())

        val restored = AutoPilotRulesEngine.undo(applied)
        assertEquals(1, restored)
        assertTrue(apkFile.exists())
    }

    @Test
    fun folderCompareAndOneWaySyncCopiesMissingAndNewerFiles() {
        val left = tempFolder.newFolder("left")
        val right = tempFolder.newFolder("right")

        val onlyLeft = File(left, "new.txt").apply { writeText("hello") }
        val onlyRight = File(right, "keep_me.txt").apply { writeText("preserve") }
        val leftMod = File(left, "doc.txt").apply {
            writeText("updated version")
            setLastModified(System.currentTimeMillis())
        }
        val rightMod = File(right, "doc.txt").apply {
            writeText("old")
            setLastModified(System.currentTimeMillis() - 60_000L)
        }

        val report = FolderSyncEngine.compare(left, right)
        assertEquals(1, report.onlyLeftCount)
        assertEquals(1, report.onlyRightCount)
        assertEquals(1, report.modifiedCount)
        assertEquals(SyncStatus.ONLY_LEFT, report.entries.first { it.relativePath == "new.txt" }.status)

        val synced = FolderSyncEngine.syncLeftToRight(report)
        assertEquals(2, synced)
        assertTrue(onlyLeft.exists())
        assertTrue(onlyRight.exists()) // Must not delete right-only files
        assertEquals("hello", File(right, "new.txt").readText())
        assertEquals(leftMod.readText(), rightMod.readText())
    }
}
