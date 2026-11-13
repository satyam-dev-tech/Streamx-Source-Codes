package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Cs3PluginManagerIntegrationTest {

    @Test
    fun testHdHub4uDexClassExtraction() {
        val file = findFile("HDhub4u_v57.cs3")
        if (file == null || !file.exists()) return

        val classNames = extractClassNamesFromZip(file)
        assertTrue("HDhub4u_v57.cs3 must contain com.hdhub4u.HDhub4uPlugin",
            classNames.contains("com.hdhub4u.HDhub4uPlugin"))
        assertTrue("HDhub4u_v57.cs3 must contain com.hdhub4u.HDhub4uProvider",
            classNames.contains("com.hdhub4u.HDhub4uProvider"))
    }

    @Test
    fun testMovieBoxProviderDexClassExtraction() {
        val file = findFile("MovieBoxProvider_v40.cs3")
        if (file == null || !file.exists()) return

        val classNames = extractClassNamesFromZip(file)
        assertTrue("MovieBoxProvider_v40.cs3 must contain com.MovieBox.MovieBoxProviderPlugin",
            classNames.contains("com.MovieBox.MovieBoxProviderPlugin"))
        assertTrue("MovieBoxProvider_v40.cs3 must contain com.MovieBox.MovieBoxProvider",
            classNames.contains("com.MovieBox.MovieBoxProvider"))
    }

    private fun extractClassNamesFromZip(file: File): List<String> {
        val classNames = mutableListOf<String>()
        java.util.zip.ZipFile(file).use { zip ->
            val dexEntries = zip.entries().asSequence().filter { it.name.endsWith(".dex", ignoreCase = true) }
            for (entry in dexEntries) {
                val bytes = zip.getInputStream(entry).readBytes()
                val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val stringIdsSize = buffer.getInt(0x38)
                val stringIdsOff = buffer.getInt(0x3C)
                val typeIdsSize = buffer.getInt(0x40)
                val typeIdsOff = buffer.getInt(0x44)
                val classDefsSize = buffer.getInt(0x60)
                val classDefsOff = buffer.getInt(0x64)

                fun getString(stringIdx: Int): String? {
                    if (stringIdx < 0 || stringIdx >= stringIdsSize) return null
                    val offset = buffer.getInt(stringIdsOff + stringIdx * 4)
                    if (offset < 0 || offset >= bytes.size) return null
                    var pos = offset
                    while (pos < bytes.size && (bytes[pos].toInt() and 0x80) != 0) pos++
                    pos++
                    val start = pos
                    while (pos < bytes.size && bytes[pos] != 0.toByte()) pos++
                    return if (pos <= bytes.size && pos > start) String(bytes, start, pos - start, Charsets.UTF_8) else null
                }

                fun getTypeDescriptor(typeIdx: Int): String? {
                    if (typeIdx < 0 || typeIdx >= typeIdsSize) return null
                    val stringIdx = buffer.getInt(typeIdsOff + typeIdx * 4)
                    return getString(stringIdx)
                }

                for (i in 0 until classDefsSize) {
                    val classDefPos = classDefsOff + i * 32
                    if (classDefPos + 4 > bytes.size) break
                    val classIdx = buffer.getInt(classDefPos)
                    val descriptor = getTypeDescriptor(classIdx) ?: continue
                    if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
                        classNames.add(descriptor.substring(1, descriptor.length - 1).replace('/', '.'))
                    }
                }
            }
        }
        return classNames
    }

    private fun findFile(name: String): File? {
        val candidates = listOf(
            File(name),
            File("..", name),
            File("app", name),
            File("../app", name),
            File("C:/Users/chand/OneDrive/Desktop/streamx/$name")
        )
        return candidates.firstOrNull { it.exists() }
    }
}
