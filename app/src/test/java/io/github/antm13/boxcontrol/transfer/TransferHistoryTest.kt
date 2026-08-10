package io.github.antm13.boxcontrol.transfer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferHistoryTest {
    @Test
    fun `failure history excludes sensitive error details`() {
        val token = "secret-download-token"
        val detail = transferFailureHistoryDetail(IllegalArgumentException("https://example.test/file?$token"))

        assertTrue(detail.contains("IllegalArgumentException"))
        assertFalse(detail.contains(token))
        assertFalse(detail.contains("example.test"))
    }
}
