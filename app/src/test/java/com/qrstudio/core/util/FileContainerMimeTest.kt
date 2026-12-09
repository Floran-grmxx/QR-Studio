package com.qrstudio.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FileContainerMimeTest {

    @Test
    fun `whitelisted types are kept`() {
        assertEquals("image/png", FileContainer.safeMimeType("image/png"))
        assertEquals("image/jpeg", FileContainer.safeMimeType("image/jpg"))
        assertEquals("application/pdf", FileContainer.safeMimeType("APPLICATION/PDF"))
        assertEquals("text/plain", FileContainer.safeMimeType("text/plain"))
    }

    @Test
    fun `executable or active types become inert`() {
        assertEquals(
            "application/octet-stream",
            FileContainer.safeMimeType("application/vnd.android.package-archive")
        )
        assertEquals("text/plain", FileContainer.safeMimeType("text/html"))
        assertEquals("application/octet-stream", FileContainer.safeMimeType("image/svg+xml"))
        assertEquals("application/octet-stream", FileContainer.safeMimeType(""))
    }
}
