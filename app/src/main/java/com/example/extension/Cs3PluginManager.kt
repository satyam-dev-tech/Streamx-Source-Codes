package com.example.extension

import android.util.Log
import com.example.model.CloudStreamPluginManifest
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/**
 * Manages CloudStream .cs3 plugin loading and execution.
 * 
 * .cs3 files are compiled ZIP/DEX archives that contain a BasePlugin subclass and a manifest.json.
 * When loaded, the plugin's load() method is called, which registers MainAPI instances into APIHolder.
 */
class Cs3PluginManager(private val httpClient: OkHttpClient = ProviderHttp.client) {

    companion object {
        private const val TAG = "Cs3PluginManager"
        private val loadMutex = Mutex()
    }

    /** Load a .cs3 plugin file and return its MainAPI instances */
    suspend fun loadPlugin(file: File, manifest: CloudStreamPluginManifest): PluginLoadResult = loadMutex.withLock {
        withContext(Dispatchers.IO) {
        Log.d(TAG, "[Stage 1/6] Starting .cs3 plugin load for '${manifest.name}' (Internal ID: ${manifest.internalName}, Version: ${manifest.version})")
        Log.d(TAG, "[Stage 1/6] Target file path: ${file.absolutePath}, Size: ${file.length()} bytes")

        if (!file.exists() || file.length() == 0L) {
            val err = "CS3 archive file does not exist or is empty: ${file.absolutePath}"
            Log.e(TAG, "[Stage 1/6 ERROR] $err")
            return@withContext PluginLoadResult.Failure(err)
        }

        // Validate ZIP archive integrity before handing to DexClassLoader
        val validZip = try {
            ZipFile(file).use { zip -> zip.size() > 0 }
        } catch (e: Throwable) {
            Log.e(TAG, "[Stage 1/6 ERROR] Corrupt .cs3 archive '${file.name}': ${e.message}")
            runCatching { file.delete() }
            return@withContext PluginLoadResult.Failure("Corrupt .cs3 file (deleted for clean retry): ${e.message}")
        }
        if (!validZip) {
            runCatching { file.delete() }
            return@withContext PluginLoadResult.Failure("Empty .cs3 archive (deleted for clean retry)")
        }

        // 1. Mark file read-only (Android 14+ requirement for DexClassLoader)
        try {
            if (file.canWrite()) {
                val readOnlySet = file.setReadOnly()
                Log.d(TAG, "[Stage 1/6] File marked read-only for Android 14+ DEX loader compliance: $readOnlySet")
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "[Stage 1/6 WARNING] Failed to set read-only on file: ${e.message}")
        }

        // 2. Extract pluginClassName from manifest.json inside the .cs3 ZIP archive
        var pluginClassName: String? = extractPluginClassNameFromZip(file)
        Log.d(TAG, "[Stage 2/6] Extracted pluginClassName from ZIP manifest.json: '$pluginClassName'")

        if (pluginClassName.isNullOrBlank()) {
            // Fallback: try rawJson
            pluginClassName = tryExtractClassNameFromRawJson(manifest.rawJson)
            Log.d(TAG, "[Stage 2/6] Fallback class name from raw JSON: '$pluginClassName'")
        }

        // 3. Create DexClassLoader with app process ClassLoader as parent (isolated dex-opt per plugin)
        val parentClassLoader = Cs3PluginManager::class.java.classLoader
            ?: ClassLoader.getSystemClassLoader()
        val dexOutputDir = File(file.parentFile, "dex-opt/${file.nameWithoutExtension}")
        dexOutputDir.mkdirs()

        Log.d(TAG, "[Stage 3/6] Creating DexClassLoader for ${file.name} with parent: ${parentClassLoader.javaClass.name}")

        val classLoader = try {
            DexClassLoader(
                file.absolutePath,
                dexOutputDir.absolutePath,
                null,
                parentClassLoader
            )
        } catch (e: Throwable) {
            val err = "Failed to construct DexClassLoader: ${e.message}"
            Log.e(TAG, "[Stage 3/6 ERROR] $err", e)
            return@withContext PluginLoadResult.Failure(err)
        }

        // 4. Load class and instantiate BasePlugin
        var targetClass: Class<*>? = null

        if (!pluginClassName.isNullOrBlank()) {
            Log.d(TAG, "[Stage 4/6] Testing manifest pluginClassName: '$pluginClassName'")
            try {
                val cls = classLoader.loadClass(pluginClassName)
                if (BasePlugin::class.java.isAssignableFrom(cls)) {
                    targetClass = cls
                    Log.d(TAG, "[Stage 4/6] Manifest pluginClassName '$pluginClassName' verified as BasePlugin subclass")
                } else {
                    Log.w(TAG, "[Stage 4/6 WARNING] Class '$pluginClassName' does not extend BasePlugin. Searching DEX archive for alternative...")
                }
            } catch (e: ClassNotFoundException) {
                Log.w(TAG, "[Stage 4/6 WARNING] Class '$pluginClassName' not found in DEX archive. Scanning DEX archive for real BasePlugin class...")
            } catch (e: Throwable) {
                Log.w(TAG, "[Stage 4/6 WARNING] Error loading '$pluginClassName': ${e.message}. Scanning DEX archive...")
            }
        }

        if (targetClass == null) {
            val dexClassNames = extractAllDexClassNamesFromZip(file)
            Log.d(TAG, "[Stage 4/6] Enumerated ${dexClassNames.size} class(es) from DEX file(s): $dexClassNames")

            for (candidate in dexClassNames) {
                try {
                    val cls = classLoader.loadClass(candidate)
                    if (BasePlugin::class.java.isAssignableFrom(cls)) {
                        targetClass = cls
                        Log.d(TAG, "[Stage 4/6 SUCCESS] Discovered real BasePlugin subclass in DEX archive: '$candidate'")
                        break
                    }
                } catch (e: Throwable) {
                    // Ignore loading failures for non-matching candidates
                }
            }
        }

        if (targetClass == null) {
            val err = "Plugin class '${pluginClassName ?: "unknown"}' not found in DEX archive and no valid BasePlugin subclass found"
            Log.e(TAG, "[Stage 4/6 ERROR] $err")
            return@withContext PluginLoadResult.Failure(err)
        }

        val pluginInstance: BasePlugin = try {
            targetClass.getDeclaredConstructor().newInstance() as BasePlugin
        } catch (e: Throwable) {
            val err = "Failed to instantiate plugin class '${targetClass.name}': ${e.message}"
            Log.e(TAG, "[Stage 4/6 ERROR] $err", e)
            return@withContext PluginLoadResult.Failure(err)
        }
        Log.d(TAG, "[Stage 4/6] Successfully instantiated BasePlugin instance for '${targetClass.name}'")

        // 5. Record initial APIHolder state, invoke load(), and check for newly registered MainAPIs
        val providersBefore = APIHolder.allProviders.toList()
        Log.d(TAG, "[Stage 5/6] Invoking BasePlugin.load(). Existing APIHolder providers count: ${providersBefore.size}")

        try {
            pluginInstance.filename = file.name
            pluginInstance.load()
        } catch (e: Throwable) {
            val err = "Exception inside BasePlugin.load() for '${manifest.name}': ${e.message}"
            Log.e(TAG, "[Stage 5/6 ERROR] $err", e)
            return@withContext PluginLoadResult.Failure(err)
        }

        val providersAfter = APIHolder.allProviders.toList()
        val newlyRegistered = providersAfter.filter { it !in providersBefore }

        Log.d(TAG, "[Stage 5/6] BasePlugin.load() finished. New APIHolder providers registered: ${newlyRegistered.size}")

        // 6. Verify MainAPI registration
        val mainApis = if (newlyRegistered.isNotEmpty()) {
            newlyRegistered
        } else {
            providersAfter.filter { it.name.equals(manifest.name, ignoreCase = true) || it.name.contains(manifest.internalName, ignoreCase = true) }
        }

        if (mainApis.isEmpty()) {
            val err = "BasePlugin.load() completed for '${manifest.name}', but no MainAPI was registered in APIHolder"
            Log.e(TAG, "[Stage 6/6 ERROR] $err")
            return@withContext PluginLoadResult.Failure(err)
        }

        Log.d(TAG, "[Stage 6/6 SUCCESS] Successfully loaded .cs3 plugin '${manifest.name}' with MainAPI(s): ${mainApis.map { it.name }}")
        PluginLoadResult.Success(mainApis, emptyList())
        }
    }

    private fun extractPluginClassNameFromZip(file: File): String? {
        return try {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("manifest.json")
                    ?: zip.entries().asSequence().firstOrNull { it.name.endsWith("manifest.json") }
                if (entry != null) {
                    zip.getInputStream(entry).use { stream ->
                        val jsonText = stream.bufferedReader().readText()
                        val json = JSONObject(jsonText)
                        json.optString("pluginClassName").takeIf { it.isNotBlank() }
                    }
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read zip archive manifest.json: ${e.message}")
            null
        }
    }

    private fun tryExtractClassNameFromRawJson(rawJson: String): String? {
        if (rawJson.isBlank()) return null
        return try {
            val json = JSONObject(rawJson)
            json.optString("pluginClassName").takeIf { it.isNotBlank() }
                ?: json.optString("url").takeIf { !it.contains("/") && it.contains(".") }
        } catch (e: Exception) {
            null
        }
    }

    private fun extractAllDexClassNamesFromZip(file: File): List<String> {
        val classNames = mutableListOf<String>()
        try {
            ZipFile(file).use { zip ->
                val dexEntries = zip.entries().asSequence().filter { it.name.endsWith(".dex", ignoreCase = true) }
                for (entry in dexEntries) {
                    zip.getInputStream(entry).use { stream ->
                        val bytes = stream.readBytes()
                        val classes = extractClassNamesFromDexBytes(bytes)
                        classNames.addAll(classes)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate DEX entries in zip archive: ${e.message}")
        }
        return classNames.distinct()
    }

    private fun extractClassNamesFromDexBytes(dexBytes: ByteArray): List<String> {
        val classNames = mutableListOf<String>()
        try {
            if (dexBytes.size < 112) return emptyList()
            if (dexBytes[0] != 'd'.code.toByte() || dexBytes[1] != 'e'.code.toByte() ||
                dexBytes[2] != 'x'.code.toByte() || dexBytes[3] != '\n'.code.toByte()) {
                return emptyList()
            }

            val buffer = ByteBuffer.wrap(dexBytes).order(ByteOrder.LITTLE_ENDIAN)

            val stringIdsSize = buffer.getInt(0x38)
            val stringIdsOff = buffer.getInt(0x3C)
            val typeIdsSize = buffer.getInt(0x40)
            val typeIdsOff = buffer.getInt(0x44)
            val classDefsSize = buffer.getInt(0x60)
            val classDefsOff = buffer.getInt(0x64)

            if (classDefsSize <= 0 || classDefsOff <= 0 || classDefsOff >= dexBytes.size) {
                return emptyList()
            }

            fun getString(stringIdx: Int): String? {
                if (stringIdx < 0 || stringIdx >= stringIdsSize) return null
                val offset = buffer.getInt(stringIdsOff + stringIdx * 4)
                if (offset < 0 || offset >= dexBytes.size) return null

                var pos = offset
                while (pos < dexBytes.size && (dexBytes[pos].toInt() and 0x80) != 0) {
                    pos++
                }
                pos++

                val start = pos
                while (pos < dexBytes.size && dexBytes[pos] != 0.toByte()) {
                    pos++
                }
                if (pos <= dexBytes.size && pos > start) {
                    return String(dexBytes, start, pos - start, Charsets.UTF_8)
                }
                return null
            }

            fun getTypeDescriptor(typeIdx: Int): String? {
                if (typeIdx < 0 || typeIdx >= typeIdsSize) return null
                val stringIdx = buffer.getInt(typeIdsOff + typeIdx * 4)
                return getString(stringIdx)
            }

            for (i in 0 until classDefsSize) {
                val classDefPos = classDefsOff + i * 32
                if (classDefPos + 4 > dexBytes.size) break
                val classIdx = buffer.getInt(classDefPos)
                val descriptor = getTypeDescriptor(classIdx) ?: continue

                if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
                    val className = descriptor.substring(1, descriptor.length - 1).replace('/', '.')
                    classNames.add(className)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error parsing DEX binary bytes: ${e.message}")
        }
        return classNames
    }
}

/** Result of attempting to load a .cs3 plugin */
sealed interface PluginLoadResult {
    data class Success(
        override val mainApis: List<MainAPI>,
        override val extractorApis: List<Any>
    ) : PluginLoadResult

    data class Failure(
        override val errorMessage: String
    ) : PluginLoadResult

    val success: Boolean get() = this is Success
    val mainApis: List<MainAPI> get() = (this as? Success)?.mainApis ?: emptyList()
    val extractorApis: List<Any> get() = (this as? Success)?.extractorApis ?: emptyList()
    val errorMessage: String? get() = (this as? Failure)?.errorMessage
}
