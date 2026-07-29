package io.github.antm13.boxcontrol.adb

import java.io.IOException
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbExceptionsTest {
    @Test
    fun hidesLowLevelIoMessagesFromUser() {
        val error = IOException("Broken pipe").asUserFacingAdbError()

        assertTrue(error is AdbException.ConnectionLost)
        assertTrue(error.message.orEmpty().contains("Соединение"))
    }

    @Test
    fun preservesSpecificAdbErrors() {
        val error = AdbException.PortClosed()

        assertSame(error, error.asUserFacingAdbError())
    }

    @Test
    fun preservesNonNetworkErrors() {
        val error = IllegalArgumentException("Некорректное значение")

        assertSame(error, error.asUserFacingAdbError())
    }
}
