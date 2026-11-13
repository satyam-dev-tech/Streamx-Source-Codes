package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

class DexInspectionTest {

    @Test
    fun inspectDexClassesInExtractedCs3Archives() {
        val hdhub4uFile = findFile("HDhub4u_v57.cs3")
        val movieboxFile = findFile("MovieBoxProvider_v40.cs3")

        if (hdhub4uFile != null && hdhub4uFile.exists()) {
            val classes = parseZipDexClasses(hdhub4uFile)
            assertTrue(classes.isNotEmpty())
            val pluginClass = classes.find { it.className == "com.hdhub4u.HDhub4uPlugin" }
            assertTrue("HDhub4uPlugin must be present in DEX", pluginClass != null)
            assertTrue("HDhub4uPlugin superclass must be com.lagradost.cloudstream3.plugins.Plugin",
                pluginClass!!.superClass == "com.lagradost.cloudstream3.plugins.Plugin")
        }

        if (movieboxFile != null && movieboxFile.exists()) {
            val classes = parseZipDexClasses(movieboxFile)
            assertTrue(classes.isNotEmpty())
            val pluginClass = classes.find { it.className == "com.MovieBox.MovieBoxProviderPlugin" }
            assertTrue("MovieBoxProviderPlugin must be present in DEX", pluginClass != null)
            assertTrue("MovieBoxProviderPlugin superclass must be com.lagradost.cloudstream3.plugins.Plugin",
                pluginClass!!.superClass == "com.lagradost.cloudstream3.plugins.Plugin")
        }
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

    data class DexClassInfo(val className: String, val superClass: String)

    private fun parseZipDexClasses(file: File): List<DexClassInfo> {
        val list = mutableListOf<DexClassInfo>()
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().filter { it.name.endsWith(".dex", ignoreCase = true) }
            for (entry in entries) {
                val bytes = zip.getInputStream(entry).readBytes()
                list.addAll(parseDexClasses(bytes))
            }
        }
        return list
    }

    private fun parseDexClasses(dexBytes: ByteArray): List<DexClassInfo> {
        val list = mutableListOf<DexClassInfo>()
        if (dexBytes.size < 112) return list
        val buffer = ByteBuffer.wrap(dexBytes).order(ByteOrder.LITTLE_ENDIAN)

        val stringIdsSize = buffer.getInt(0x38)
        val stringIdsOff = buffer.getInt(0x3C)
        val typeIdsSize = buffer.getInt(0x40)
        val typeIdsOff = buffer.getInt(0x44)
        val classDefsSize = buffer.getInt(0x60)
        val classDefsOff = buffer.getInt(0x64)

        fun getString(stringIdx: Int): String? {
            if (stringIdx < 0 || stringIdx >= stringIdsSize) return null
            val offset = buffer.getInt(stringIdsOff + stringIdx * 4)
            if (offset < 0 || offset >= dexBytes.size) return null
            var pos = offset
            while (pos < dexBytes.size && (dexBytes[pos].toInt() and 0x80) != 0) pos++
            pos++
            val start = pos
            while (pos < dexBytes.size && dexBytes[pos] != 0.toByte()) pos++
            return if (pos <= dexBytes.size && pos > start) {
                String(dexBytes, start, pos - start, Charsets.UTF_8)
            } else null
        }

        fun getTypeDescriptor(typeIdx: Int): String? {
            if (typeIdx < 0 || typeIdx >= typeIdsSize) return null
            val stringIdx = buffer.getInt(typeIdsOff + typeIdx * 4)
            return getString(stringIdx)
        }

        for (i in 0 until classDefsSize) {
            val classDefPos = classDefsOff + i * 32
            if (classDefPos + 8 > dexBytes.size) break
            val classIdx = buffer.getInt(classDefPos)
            val superIdx = buffer.getInt(classDefPos + 8)

            val classDesc = getTypeDescriptor(classIdx)
            val superDesc = getTypeDescriptor(superIdx)

            if (classDesc != null && classDesc.startsWith("L") && classDesc.endsWith(";")) {
                val clsName = classDesc.substring(1, classDesc.length - 1).replace('/', '.')
                val superName = if (superDesc != null && superDesc.startsWith("L") && superDesc.endsWith(";")) {
                    superDesc.substring(1, superDesc.length - 1).replace('/', '.')
                } else superDesc ?: ""
                list.add(DexClassInfo(clsName, superName))
            }
        }
        return list
    }
}
