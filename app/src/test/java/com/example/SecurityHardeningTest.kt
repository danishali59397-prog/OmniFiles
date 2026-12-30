package com.example

import com.example.data.files.ArchiveHelper
import com.example.data.preferences.PinHasher
import com.example.data.transfer.OmniDropServer
import com.example.data.update.UpdateVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecurityHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- Zip Slip / Path Traversal ---

    @Test(expected = SecurityException::class)
    fun zipSlip_blocksParentTraversal() {
        val dest = tempFolder.newFolder("dest1")
        ArchiveHelper.safeResolveTarget(dest, "foo/../../outside.txt")
    }

    @Test(expected = SecurityException::class)
    fun zipSlip_blocksAbsoluteUnixPath() {
        val dest = tempFolder.newFolder("dest2")
        ArchiveHelper.safeResolveTarget(dest, "/etc/passwd")
    }

    @Test(expected = SecurityException::class)
    fun zipSlip_blocksWindowsBackslashTraversal() {
        val dest = tempFolder.newFolder("dest3")
        ArchiveHelper.safeResolveTarget(dest, "..\\..\\windows\\win.ini")
    }

    @Test(expected = SecurityException::class)
    fun zipSlip_blocksSiblingPrefixTrap() {
        val dest = tempFolder.newFolder("extract")
        tempFolder.newFolder("extract_evil")
        ArchiveHelper.safeResolveTarget(dest, "../extract_evil/pwn.sh")
    }

    // --- Update SHA-256 & URL Verification ---

    @Test
    fun updateVerifier_acceptsOnlyTrustedHttpsGitHubReleaseUrls() {
        val repo = "owner/omnifiles"
        assertTrue(UpdateVerifier.isTrustedDownloadUrl("https://github.com/owner/omnifiles/releases/download/latest/OmniFiles.apk", repo))
        assertFalse(UpdateVerifier.isTrustedDownloadUrl("http://github.com/owner/omnifiles/releases/download/latest/OmniFiles.apk", repo))
        assertFalse(UpdateVerifier.isTrustedDownloadUrl("https://evil.example/owner/omnifiles/releases/download/latest/OmniFiles.apk", repo))
        assertFalse(UpdateVerifier.isTrustedDownloadUrl("https://github.com/other/repo/releases/download/latest/OmniFiles.apk", repo))
        assertFalse(UpdateVerifier.isTrustedDownloadUrl("https://github.com/owner/omnifiles/releases/../evil.apk", repo))
    }

    @Test
    fun updateVerifier_validatesSha256AndCertFingerprint() {
        val apk = tempFolder.newFile("fake.apk").apply { writeText("omnifiles-payload") }
        val expected = UpdateVerifier.computeSha256(apk)
        assertEquals(64, expected.length)
        assertTrue(UpdateVerifier.verifySha256(expected, expected.uppercase()))
        assertFalse(UpdateVerifier.verifySha256("0".repeat(64), expected))
        assertFalse(UpdateVerifier.verifySha256("", expected))

        val fp = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        assertTrue(UpdateVerifier.verifyCertFingerprint(fp, fp.lowercase().replace(":", "")))
        assertFalse(UpdateVerifier.verifyCertFingerprint(fp, "11:22:33:44:55:66:77:88:99:00:AA:BB:CC:DD:EE:FF"))
        assertFalse(UpdateVerifier.verifyCertFingerprint(null, fp))
    }

    // --- Salted PBKDF2 PIN Hashing ---

    @Test
    fun pinHasher_usesUniqueSaltsAndVerifiesCorrectly() {
        val salt1 = PinHasher.generateSalt()
        val salt2 = PinHasher.generateSalt()
        val hash1 = PinHasher.hashPbkdf2("4829", salt1)
        val hash2 = PinHasher.hashPbkdf2("4829", salt2)

        assertTrue(PinHasher.verifyPbkdf2("4829", salt1, hash1))
        assertFalse(PinHasher.verifyPbkdf2("9999", salt1, hash1))
        assertFalse(hash1.contentEquals(hash2))
    }

    // --- OmniDrop Session PIN ---

    @Test
    fun omniDrop_generatesSixDigitRandomPin() {
        repeat(20) {
            val pin = OmniDropServer.generateRandomPin()
            assertEquals(6, pin.length)
            assertTrue(pin.all(Char::isDigit))
            assertTrue(pin.toInt() in 100_000..999_999)
        }
    }
}
