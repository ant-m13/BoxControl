package io.github.antm13.boxcontrol.adb

import java.io.IOException

sealed class AdbException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class HostUnreachable(cause: Throwable? = null) : AdbException("IP-адрес недоступен. Проверьте адрес и сетевой маршрут.", cause)
    class PortClosed(cause: Throwable? = null) : AdbException("Порт закрыт или ADB по сети выключен.", cause)
    class AuthorizationTimeout : AdbException("Ключ не подтверждён на экране приставки.")
    class PairingRequired(cause: Throwable? = null) : AdbException("Требуется Wireless Debugging pairing или сохранённый ключ отозван.", cause)
    class Protocol(message: String) : AdbException("Ошибка протокола ADB: $message")
    class PermissionDenied(details: String) : AdbException("Недостаточно прав: $details")
    class Unsupported(details: String) : AdbException("Команда не поддерживается: $details")
    class ConnectionLost(cause: Throwable? = null) : AdbException("Соединение с приставкой потеряно.", cause)
}

internal fun Throwable.asUserFacingAdbError(): Throwable = when (this) {
    is AdbException -> this
    is IOException -> AdbException.ConnectionLost(this)
    else -> this
}
