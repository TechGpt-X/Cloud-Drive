package com.cloudgallery.app

import com.cloudgallery.app.security.LogSanitizer
import com.cloudgallery.app.security.ZipSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SecurityAndSafetyTest {

    @Test
    fun logSanitizer_redacts_bearer_oauth_tokens_and_emails() {
        val raw = """
            Authorization: Bearer ya29.a0AfH6SMC_secret_token_xyz
            refresh={"refresh_token":"1//0gABCDEFGH","access_token":"ya29.test123"}
            url=https://example.com?access_token=mysecret&foo=1
            user=rehaan.dev@gmail.com
        """.trimIndent()

        val cleaned = LogSanitizer.sanitize(raw)
        assertFalse(cleaned.contains("ya29."))
        assertFalse(cleaned.contains("1//0gABCDEFGH"))
        assertFalse(cleaned.contains("mysecret"))
        assertFalse(cleaned.contains("rehaan.dev@gmail.com"))
        assertTrue(cleaned.contains("[REDACTED]"))
    }

    @Test
    fun zipSafety_blocks_path_traversal_and_oversized_archives() {
        val safeDir = File("build/tmp/zip_safe_test")
        var blocked = false
        try {
            ZipSafety.validateSafeEntryPath(safeDir, "../../etc/passwd")
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected SecurityException for path traversal", blocked)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("docs/readme.txt"))
            zos.write("hello cloud gallery".toByteArray())
            zos.closeEntry()
        }
        val entries = ZipSafety.inspectZipStream(ByteArrayInputStream(baos.toByteArray()))
        assertEquals(1, entries.size)
        assertEquals("docs/readme.txt", entries.first().name)

        // Ensure zip-bomb exceeding maxTotalBytes fails
        var sizeBlocked = false
        try {
            ZipSafety.inspectZipStream(ByteArrayInputStream(baos.toByteArray()), maxTotalBytes = 5L)
        } catch (_: SecurityException) {
            sizeBlocked = true
        }
        assertTrue("Expected SecurityException for oversized archive", sizeBlocked)
    }
}
