package com.shrivatsav.monomail.core.data.auth

internal fun isMaintainedMicrosoftConfig(clientId: String, redirect: String, packageName: String): Boolean {
    val parsed = runCatching { java.util.UUID.fromString(clientId) }.getOrNull() ?: return false
    return parsed.toString().equals(clientId, ignoreCase = true) &&
        parsed != java.util.UUID(0, 0) &&
        packageName == "de.qwqc.monomail" &&
        redirect == "msauth://de.qwqc.monomail/Eo4E95sGFuu%2FG0AhnJL%2FA4B%2FDEs%3D"
}
