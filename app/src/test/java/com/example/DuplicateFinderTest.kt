package com.example

import com.example.data.files.DuplicateMatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DuplicateFinderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun findDuplicates_groupsIdenticalContentWithDifferentNamesAndIgnoresSameSizeUnique() {
        val f1 = tempFolder.newFile("photo_a.bin").apply { writeBytes(ByteArray(2048) { 7 }) }
        val f2 = tempFolder.newFile("backup_copy.bin").apply { writeBytes(ByteArray(2048) { 7 }) }
        val f3 = tempFolder.newFile("same_size_diff.bin").apply { writeBytes(ByteArray(2048) { 9 }) }
        val f4 = tempFolder.newFile("small.bin").apply { writeBytes(ByteArray(512) { 1 }) }

        val groups = DuplicateMatcher.findDuplicates(listOf(f1, f2, f3, f4))

        assertEquals(1, groups.size)
        assertEquals(2, groups[0].files.size)
        assertEquals(2048L, groups[0].wastedBytes)
    }

    @Test
    fun findDuplicates_returnsEmptyWhenAllUnique() {
        val f1 = tempFolder.newFile("u1.txt").apply { writeText("alpha content 1") }
        val f2 = tempFolder.newFile("u2.txt").apply { writeText("beta content 22") }

        val groups = DuplicateMatcher.findDuplicates(listOf(f1, f2))
        assertEquals(0, groups.size)
    }
}
