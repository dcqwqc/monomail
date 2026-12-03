package com.shrivatsav.monomail.core.data.settings

import java.util.Locale

object BlockedSenderRules {
    fun normalize(sender: String): String = sender.trim().lowercase(Locale.ROOT)

    fun isValid(sender: String): Boolean =
        sender.isNotBlank() && sender.count { it == '@' } == 1 &&
            sender.substringBefore('@').isNotBlank() && sender.substringAfter('@').contains('.') &&
            sender.none { it.isWhitespace() }

    fun matches(sender: String, blocked: Set<String>): Boolean = normalize(sender) in blocked
}
