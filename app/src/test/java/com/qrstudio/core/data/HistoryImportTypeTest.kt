package com.qrstudio.core.data

import com.qrstudio.core.qr.QrType
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryImportTypeTest {

    @Test
    fun `an imported entry cannot pass a dangerous scheme off as a link`() {
        assertEquals(
            QrType.TEXT,
            HistoryRepository.resolveType("URL", "intent://scan/#Intent;scheme=zxing;end", trustStoredType = false)
        )
        assertEquals(
            QrType.TEXT,
            HistoryRepository.resolveType("URL", "javascript:alert(1)", trustStoredType = false)
        )
    }

    @Test
    fun `an imported entry gets the type of its real content`() {
        assertEquals(
            QrType.URL,
            HistoryRepository.resolveType("TEXT", "https://example.com", trustStoredType = false)
        )
    }

    @Test
    fun `the app's own history keeps its stored type`() {
        assertEquals(QrType.WIFI, HistoryRepository.resolveType("WIFI", "whatever", trustStoredType = true))
        assertEquals(QrType.TEXT, HistoryRepository.resolveType("BOGUS", "whatever", trustStoredType = true))
    }
}
