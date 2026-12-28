package com.shrivatsav.monomail.core.data.settings

import java.util.Locale

/**
 * Pure, zero-Android-dependency sender blocking rule engine.
 *
 * Supported rule formats:
 * - Exact address: `alice@example.com`
 * - Domain rule: `@example.com` (also matches subdomains like `promo.example.com`;
 *   wildcard shorthand `*.example.com` normalizes to `@example.com`)
 */
object BlockedSenderRules {
    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

    fun extractAddress(raw: String): String {
        val trimmed = raw.trim()
        val angleStart = trimmed.indexOf('<')
        val angleEnd = trimmed.indexOf('>', startIndex = angleStart + 1)
        val candidate = if (angleStart >= 0 && angleEnd > angleStart) {
            trimmed.substring(angleStart + 1, angleEnd)
        } else {
            trimmed
        }
        return candidate.trim().lowercase(Locale.ROOT)
    }

    fun normalize(ruleOrSender: String): String {
        val extracted = extractAddress(ruleOrSender)
        return when {
            extracted.startsWith("*.") -> "@" + extracted.removePrefix("*.")
            else -> extracted
        }
    }

    fun isValidDomain(domain: String): Boolean {
        if (domain.isBlank() || domain.length > 253 || domain.any { it.isWhitespace() }) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        if (labels.last().length < 2) return false
        return labels.all { DOMAIN_LABEL_REGEX.matches(it) }
    }

    fun isValidAddress(sender: String): Boolean {
        val normalized = extractAddress(sender)
        if (normalized.isBlank() || normalized.any { it.isWhitespace() }) return false
        if (normalized.count { it == '@' } != 1) return false
        val local = normalized.substringBefore('@')
        val domain = normalized.substringAfter('@')
        return local.isNotBlank() && isValidDomain(domain)
    }

    fun isValidDomainRule(rule: String): Boolean {
        val normalized = normalize(rule)
        if (!normalized.startsWith("@") || normalized.count { it == '@' } != 1) return false
        return isValidDomain(normalized.removePrefix("@"))
    }

    fun isValid(rule: String): Boolean {
        val normalized = normalize(rule)
        return isValidAddress(normalized) || isValidDomainRule(normalized)
    }

    fun domainRuleFor(sender: String): String? {
        val address = extractAddress(sender)
        if (!isValidAddress(address)) return null
        return "@" + address.substringAfter('@')
    }

    fun isSelfRule(rule: String, accountEmail: String): Boolean {
        val normalizedRule = normalize(rule)
        val normalizedAccount = extractAddress(accountEmail)
        if (!isValid(normalizedRule) || !isValidAddress(normalizedAccount)) return false
        return matches(normalizedAccount, setOf(normalizedRule))
    }

    fun canonicalize(blocked: Set<String>): Set<String> =
        blocked.map(::normalize).filter(::isValid).toSet()

    fun matchesRule(sender: String, rule: String): Boolean {
        val address = extractAddress(sender)
        val normalizedRule = normalize(rule)
        if (!isValidAddress(address) || !isValid(normalizedRule)) return false
        if (normalizedRule.startsWith("@")) {
            val ruleDomain = normalizedRule.removePrefix("@")
            val senderDomain = address.substringAfter('@')
            return senderDomain == ruleDomain || senderDomain.endsWith(".$ruleDomain")
        }
        return address == normalizedRule
    }

    fun matches(sender: String, blocked: Set<String>): Boolean {
        val address = extractAddress(sender)
        if (!isValidAddress(address)) return false
        return blocked.any { matchesRule(address, it) }
    }

    fun matchingRules(sender: String, blocked: Set<String>): Set<String> {
        val address = extractAddress(sender)
        if (!isValidAddress(address)) return emptySet()
        return canonicalize(blocked).filterTo(LinkedHashSet()) { matchesRule(address, it) }
    }

    fun update(blockedSenders: Set<String>, rule: String, blocked: Boolean): Set<String> {
        val normalized = normalize(rule)
        require(isValid(normalized))
        val existing = canonicalize(blockedSenders)
        return if (blocked) existing + normalized else existing - normalized
    }

    fun <T> visibleMessages(
        messages: List<T>,
        blockedByAccount: Map<String, Set<String>>,
        accountId: (T) -> String,
        sender: (T) -> String,
    ): List<T> = messages.filterNot { message ->
        matches(sender(message), blockedByAccount[accountId(message)].orEmpty())
    }
}
