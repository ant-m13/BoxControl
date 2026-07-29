package io.github.antm13.boxcontrol.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShellSafetyTest {
    @Test
    fun `valid package is accepted`() {
        assertEquals("com.example.tv_app", ShellSafety.packageName("com.example.tv_app"))
    }

    @Test
    fun `shell expression is rejected as package`() {
        assertThrows(IllegalArgumentException::class.java) {
            ShellSafety.packageName("com.example;reboot")
        }
    }

    @Test
    fun `single quote is escaped without leaving quoted value`() {
        assertEquals("'movie'\\''s file'", ShellSafety.text("movie's file"))
    }

    @Test
    fun `relative and control-character paths are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { ShellSafety.path("sdcard/file") }
        assertThrows(IllegalArgumentException::class.java) { ShellSafety.path("/sdcard/bad\nname") }
    }
}

