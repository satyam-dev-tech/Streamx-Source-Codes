package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HDhub4uMethodInspectionTest {

    @Test
    fun testHDhub4uProviderMethodsInDex() {
        val file1 = findFile("HDhub4u_v57.cs3") ?: return
        val methods1 = parseDexMethodNames(file1, "com.hdhub4u.HDhub4uProvider")

        assertTrue("HDhub4uProvider must contain mainUrl", methods1.contains("mainUrl"))

        val file2 = findFile("MovieBoxProvider_v40.cs3") ?: return
        val methods2 = parseDexMethodNames(file2, "com.MovieBox.MovieBoxProvider")

        assertTrue("MovieBoxProvider must contain mainUrl", methods2.contains("mainUrl"))
    }

    private fun parseDexMethodNames(file: File, targetClass: String): List<String> {
        val methodNames = mutableListOf<String>()
        java.util.zip.ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().filter { it.name.endsWith(".dex", ignoreCase = true) }
            for (entry in entries) {
                val bytes = zip.getInputStream(entry).readBytes()
                val methods = parseMethodsFromDexBytes(bytes, targetClass)
                methodNames.addAll(methods)
            }
        }
        return methodNames
    }

    private fun parseMethodsFromDexBytes(dexBytes: ByteArray, targetClass: String): List<String> {
        val methodsList = mutableListOf<String>()
        if (dexBytes.size < 112) return emptyList()
        val buffer = java.nio.ByteBuffer.wrap(dexBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)

        val stringIdsSize = buffer.getInt(0x38)
        val stringIdsOff = buffer.getInt(0x3C)
        val typeIdsSize = buffer.getInt(0x40)
        val typeIdsOff = buffer.getInt(0x44)
        val methodIdsSize = buffer.getInt(0x50)
        val methodIdsOff = buffer.getInt(0x54)

        fun getString(stringIdx: Int): String? {
            if (stringIdx < 0 || stringIdx >= stringIdsSize) return null
            val offset = buffer.getInt(stringIdsOff + stringIdx * 4)
            if (offset < 0 || offset >= dexBytes.size) return null
            var pos = offset
            while (pos < dexBytes.size && (dexBytes[pos].toInt() and 0x80) != 0) pos++
            pos++
            val start = pos
            while (pos < dexBytes.size && dexBytes[pos] != 0.toByte()) pos++
            return if (pos <= dexBytes.size && pos > start) String(dexBytes, start, pos - start, Charsets.UTF_8) else null
        }

        fun getTypeDescriptor(typeIdx: Int): String? {
            if (typeIdx < 0 || typeIdx >= typeIdsSize) return null
            val stringIdx = buffer.getInt(typeIdsOff + typeIdx * 4)
            return getString(stringIdx)
        }

        val targetDescriptor = "L" + targetClass.replace('.', '/') + ";"

        for (i in 0 until methodIdsSize) {
            val off = methodIdsOff + i * 8
            if (off + 8 > dexBytes.size) break
            val classIdx = buffer.getShort(off).toInt() and 0xFFFF
            val nameIdx = buffer.getInt(off + 4)

            val classDesc = getTypeDescriptor(classIdx)
            if (classDesc == targetDescriptor) {
                val methodName = getString(nameIdx)
                if (methodName != null) {
                    methodsList.add(methodName)
                }
            }
        }
        return methodsList.distinct()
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
