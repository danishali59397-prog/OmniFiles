package com.example

import com.example.data.files.ArchiveHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizeEntryPath_cleansSlashes() {
        assertEquals("dir/sub/file.txt", ArchiveHelper.normalizeEntryPath("\\dir\\sub/file.txt/"))
        assertEquals("", ArchiveHelper.normalizeEntryPath("///"))
    }

    @Test(expected = SecurityException::class)
    fun safeResolveTarget_blocksZipSlipTraversal() {
        val dest = tempFolder.newFolder("extract")
        ArchiveHelper.safeResolveTarget(dest, "../../evil.sh")
    }

    @Test
    fun safeResolveTarget_allowsNestedPath() {
        val dest = tempFolder.newFolder("extract_ok")
        val resolved = ArchiveHelper.safeResolveTarget(dest, "docs/readme.md")
        assertTrue(resolved.canonicalPath.startsWith(dest.canonicalPath))
    }

    @Test
    fun listVirtualChildren_buildsDirectTreeAtRootAndSubfolder() {
        val entries = listOf(
            ArchiveHelper.RawArchiveEntry("docs/a.pdf", false, 100, 1L),
            ArchiveHelper.RawArchiveEntry("docs/sub/b.txt", false, 200, 2L),
            ArchiveHelper.RawArchiveEntry("readme.md", false, 50, 3L)
        )

        val root = ArchiveHelper.listVirtualChildren(entries, "", "/x.zip")
        assertEquals(listOf("docs", "readme.md"), root.map { it.name })
        assertTrue(root[0].isDirectory)

        val docs = ArchiveHelper.listVirtualChildren(entries, "docs", "/x.zip")
        assertEquals(listOf("sub", "a.pdf"), docs.map { it.name })
    }
}
