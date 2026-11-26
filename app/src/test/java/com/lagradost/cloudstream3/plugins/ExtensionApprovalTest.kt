package com.lagradost.cloudstream3.plugins

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionApprovalTest {
    @get:Rule
    val storage = TemporaryFolder()

    @Test
    fun acceptsCloudStreamArchiveLayout() {
        ExtensionApproval.validatePackage(archive(hasManifest = true, validDexHeader = true))
    }

    @Test
    fun rejectsArchiveWithoutManifest() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionApproval.validatePackage(archive(hasManifest = false, validDexHeader = true))
        }
    }

    @Test
    fun rejectsArchiveWithInvalidBytecodeHeader() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionApproval.validatePackage(archive(hasManifest = true, validDexHeader = false))
        }
    }

    @Test
    fun rejectsCleartextExtensionDownload() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionApproval.requireHttps("http://example.invalid/extension.cs3")
        }
    }

    private fun archive(hasManifest: Boolean, validDexHeader: Boolean): File {
        val file = storage.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            if (hasManifest) {
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write("""{"pluginClassName":"example.SamplePlugin"}""".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(if (validDexHeader) "dex\n035\u0000".toByteArray() else "bad".toByteArray())
            zip.closeEntry()
        }
        return file
    }
}
