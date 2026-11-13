package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamXDatabase
import com.example.extension.CloudStreamRepoParser
import com.example.extension.ExtensionRepositoryManager
import com.example.extension.ProviderState
import com.example.model.ContentType
import com.example.model.ExtensionCompatibility
import com.example.model.MediaItem
import com.example.model.RepoValidationResult
import com.example.model.isExecutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudStreamRepoIntegrationTest {

    private lateinit var parser: CloudStreamRepoParser

    @Before
    fun setup() {
        parser = CloudStreamRepoParser()
    }

    @Test
    fun githubUrlsAreNormalizedWithoutAssumingDefaultBranch() {
        assertTrue(parser.isValidUrl("https://example.com/repo.json"))
        assertFalse(parser.isValidUrl(""))
        assertFalse(parser.isValidUrl("ftp://example.com/repo.json"))

        // A bare repository tries the CloudStream build branch first.
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/refs/heads/builds/repo.json",
            parser.normalizeUrl("https://github.com/owner/repo")
        )

        // Explicit non-default branches are preserved.
        val blob = parser.resolveCandidateUrls("https://github.com/owner/repo/blob/builds/repo.json")
        assertTrue(blob.contains("https://raw.githubusercontent.com/owner/repo/refs/heads/builds/repo.json"))

        val raw = parser.resolveCandidateUrls("https://raw.githubusercontent.com/owner/repo/refs/heads/custom/plugins.json")
        assertEquals("https://raw.githubusercontent.com/owner/repo/refs/heads/custom/plugins.json", raw.first())
    }

    @Test
    fun repoManifestParsesExecutableDeclarativePlugin() = runBlocking {
        val repo = """
            {
              "name": "Declarative Test Repo",
              "description": "Test repository",
              "manifestVersion": 2,
              "plugins": [
                {
                  "name": "Static Catalogue",
                  "internalName": "test.static.catalogue",
                  "version": 3,
                  "description": "Ships its own catalogue",
                  "authors": ["Tester"],
                  "tvTypes": ["Movie"],
                  "streamx": {
                    "items": [
                      {
                        "id": "clip", "title": "Test Clip", "year": 2020,
                        "episodes": [
                          { "id": "full", "title": "Clip", "sources": [ { "url": "https://example.com/clip.mp4", "quality": "480p" } ] }
                        ]
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = parser.parseManifestPayload(repo, "https://example.com/repo.json")
        assertTrue(result is RepoValidationResult.Success)
        val success = result as RepoValidationResult.Success
        assertEquals(1, success.detectedPlugins.size)
        assertEquals(1, success.compatibleCount)

        val plugin = success.detectedPlugins.single()
        assertEquals(ExtensionCompatibility.COMPATIBLE, plugin.compatibility)
        assertTrue(plugin.compatibility.isExecutable())
        assertEquals(plugin.rawJson, success.repoManifest.plugins.single().rawJson)
    }

    @Test
    fun compiledCloudStreamPluginsAreReportedAsExecutableBytecode() = runBlocking {
        val list = """
            [
              {
                "name": "HDhub4u",
                "internalName": "HDhub4u",
                "version": 57,
                "description": "Compiled CloudStream plugin",
                "authors": ["Author"],
                "tvTypes": ["Movie", "TvSeries"],
                "url": "https://example.com/plugins/HDhub4u.cs3"
              }
            ]
        """.trimIndent()

        val result = parser.parseManifestPayload(list, "https://example.com/plugins.json")
        assertTrue(result is RepoValidationResult.Success)
        val plugin = (result as RepoValidationResult.Success).detectedPlugins.single()

        assertEquals(ExtensionCompatibility.BYTECODE_RESTRICTED, plugin.compatibility)
        assertTrue(plugin.compatibility.isExecutable())
        assertTrue(plugin.compatibilityReason.contains("bytecode extension"))
        assertEquals(1, result.compatibleCount)
        assertEquals(1, result.restrictedCount)
    }

    @Test
    fun malformedDeclarativeBlockIsUnsupported() = runBlocking {
        val plugin = JSONObject(
            """
            {
              "name": "Broken",
              "internalName": "test.broken",
              "version": 1,
              "tvTypes": ["Movie"],
              "streamx": { "baseUrl": "https://example.com" }
            }
            """.trimIndent()
        )
        val parsed = parser.parsePluginObject(plugin, "repo_test")
        assertEquals(ExtensionCompatibility.UNSUPPORTED, parsed.compatibility)
        assertFalse(parsed.compatibility.isExecutable())
    }

    @Test
    fun nonJsonPayloadIsRejectedWithAReason() = runBlocking {
        val result = parser.parseManifestPayload("<html>404</html>", "https://example.com/repo.json")
        assertTrue(result is RepoValidationResult.Error)
        assertTrue((result as RepoValidationResult.Error).message.contains("Unsupported repository format"))
    }

    @Test
    fun registeredProviderSearchesAndResolvesItsOwnSources() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamXDatabase.getInstance(context)
        val manager = ExtensionRepositoryManager(
            extensionDao = db.extensionDao(),
            parser = parser,
            coroutineScope = CoroutineScope(Dispatchers.Unconfined)
        )

        val plugin = JSONObject(
            """
            {
              "name": "Integration Catalogue",
              "internalName": "test.integration.catalogue",
              "version": 1,
              "description": "Local declarative catalogue",
              "authors": ["Tester"],
              "tvTypes": ["Movie"],
              "streamx": {
                "items": [
                  {
                    "id": "needle", "title": "Needle In A Haystack", "year": 2019,
                    "overview": "Integration fixture",
                    "episodes": [
                      { "id": "full", "title": "Feature",
                        "sources": [ { "url": "https://media.w3.org/2010/05/sintel/trailer.mp4", "quality": "480p" } ] }
                    ]
                  }
                ]
              }
            }
            """.trimIndent()
        )

        manager.installSinglePlugin(parser.parsePluginObject(plugin, "repo_test_integration"))

        val results = manager.searchAggregated("Needle", null)
        val found = results.firstOrNull { it.providerName == "Integration Catalogue" }
        assertNotNull("Registered provider must answer a real search", found)
        assertEquals(ContentType.MOVIE, found!!.type)
        assertEquals("test.integration.catalogue", found.providerId)

        val episode = found.episodes.single()
        val sources = manager.resolveSources(found, episode)
        assertTrue("Sources must come from the provider", sources.isSuccess)
        assertEquals("https://media.w3.org/2010/05/sintel/trailer.mp4", sources.getOrThrow().single().url)

        // The provider id is part of every media id, so it can never be resolved through another provider.
        assertEquals("test.integration.catalogue", com.example.extension.ProviderRef.providerId(found.id))
        assertEquals("needle", com.example.extension.ProviderRef.contentId(found.id))
    }

    @Test
    fun unknownProviderIsNotResolvedByTitle() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamXDatabase.getInstance(context)
        val manager = ExtensionRepositoryManager(
            extensionDao = db.extensionDao(),
            parser = parser,
            coroutineScope = CoroutineScope(Dispatchers.Unconfined)
        )

        val orphan = MediaItem(
            id = "missing.provider::title",
            title = "Sintel",
            overview = "",
            posterUrl = "",
            backdropUrl = "",
            releaseYear = 2010,
            genres = emptyList(),
            rating = 0.0,
            durationMinutes = 15,
            type = ContentType.MOVIE,
            providerId = "missing.provider",
            providerName = "Missing",
            contentId = "title"
        )

        assertNull(manager.getMediaDetails(orphan.id))
        val episode = com.example.model.Episode(
            id = "missing.provider::title/full",
            mediaId = orphan.id,
            seasonNumber = 1,
            episodeNumber = 1,
            title = "Feature",
            overview = "",
            durationMinutes = 15,
            thumbnailUrl = "",
            contentId = "title/full"
        )
        val result = manager.resolveSources(orphan, episode)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("not registered"))
    }
}
