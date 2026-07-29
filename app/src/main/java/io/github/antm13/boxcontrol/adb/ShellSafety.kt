package io.github.antm13.boxcontrol.adb

object ShellSafety {
    private val packagePattern = Regex("^[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+$")
    private val unsafeControl = Regex("[\\u0000-\\u001F\\u007F]")

    fun packageName(value: String): String {
        require(packagePattern.matches(value)) { "Некорректный package name" }
        return value
    }

    fun path(value: String): String {
        require(value.startsWith('/')) { "Требуется абсолютный путь" }
        require(!unsafeControl.containsMatchIn(value)) { "Путь содержит управляющие символы" }
        require(value.length <= 4096) { "Слишком длинный путь" }
        return quote(value)
    }

    fun text(value: String): String {
        require(!unsafeControl.containsMatchIn(value)) { "Текст содержит управляющие символы" }
        return quote(value)
    }

    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}

