package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BookmarkEntity
import com.example.data.local.StreamXDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun readAppNameFromContext() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("StreamX", appName)
  }

  @Test
  fun testRoomBookmarkPersistence() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = StreamXDatabase.getInstance(context)
    val dao = db.bookmarkDao()

    val bookmark = BookmarkEntity(
      mediaId = "test_media_1",
      title = "Test Stream Title",
      posterUrl = "https://example.com/poster.jpg",
      type = "MOVIE",
      rating = 9.2,
      releaseYear = 2024
    )
    dao.insertBookmark(bookmark)

    val list = dao.getAllBookmarks().first()
    assertEquals(1, list.size)
    assertEquals("Test Stream Title", list[0].title)

    dao.deleteBookmark("test_media_1")
    val emptyList = dao.getAllBookmarks().first()
    assertEquals(0, emptyList.size)
  }
}
