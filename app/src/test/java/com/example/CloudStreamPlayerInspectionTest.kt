package com.example

import org.junit.Assert.assertTrue
import org.junit.Test

class CloudStreamPlayerInspectionTest {

    @Test
    fun testCloudStreamLibraryPresent() {
        val cls = com.lagradost.cloudstream3.MainAPI::class.java
        assertTrue(cls.name.contains("MainAPI"))
    }
}
