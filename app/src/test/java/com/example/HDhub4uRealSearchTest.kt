package com.example

import com.example.extension.Cs3PluginManager
import com.example.model.CloudStreamPluginManifest
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HDhub4uRealSearchTest {

    @Test
    fun testHDhub4uSearchInvocation() = runBlocking {
        val file = findFile("HDhub4u_v57.cs3")
        if (file == null || !file.exists()) {
            println("HDhub4u_v57.cs3 not found on disk")
            return@runBlocking
        }

        val manager = Cs3PluginManager()
        val manifest = CloudStreamPluginManifest(
            id = "HDhub4u",
            repoId = "repo1",
            name = "HDhub4u",
            internalName = "HDhub4u",
            version = 57,
            description = "",
            authors = listOf("Author"),
            tvTypes = listOf("Movie"),
            url = "https://example.com/HDhub4u.cs3"
        )

        val loadResult = manager.loadPlugin(file, manifest)
        println("loadResult: success=${loadResult.success}, mainApis=${loadResult.mainApis.size}, error=${loadResult.errorMessage}")

        if (loadResult.success && loadResult.mainApis.isNotEmpty()) {
            val mainApi = loadResult.mainApis.first()
            println("Loaded MainAPI: name=${mainApi.name}, mainUrl=${mainApi.mainUrl}")
            try {
                val results = mainApi.search("Avatar")
                println("HDhub4u.search('Avatar') returned: ${results?.size ?: "null"} item(s)")
                results?.take(5)?.forEach { res ->
                    println(" - Result: name='${res.name}', url='${res.url}', posterUrl='${res.posterUrl}', type=${res.type}")
                }
            } catch (e: Throwable) {
                println("HDhub4u.search exception: ${e.javaClass.name}: ${e.message}")
                e.printStackTrace()
            }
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
}
