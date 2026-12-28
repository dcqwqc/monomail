package com.shrivatsav.monomail.core.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedSenderRulesTest {
    private data class Message(val account: String, val from: String, val id: Int)

    @Test
    fun restoredRulesAreCanonicalAndDiscardMalformedEntries() {
        val stored = setOf(" Sender@Example.COM ", "sender@example.com", "*.Promo.Example", "", "bad-address", "  ")
        assertEquals(setOf("sender@example.com", "@promo.example"), BlockedSenderRules.canonicalize(stored))
        assertFalse(BlockedSenderRules.matches("", stored))
        assertFalse(BlockedSenderRules.matches("bad-address", stored))
        assertEquals(setOf("sender@example.com", "@promo.example"), BlockedSenderRules.update(stored, "sender@example.com", true))
        assertEquals(setOf("@promo.example"), BlockedSenderRules.update(stored, "SENDER@EXAMPLE.COM", false))
    }

    @Test
    fun matchingIgnoresCaseWhitespaceAndDisplayNames() {
        val blocked = setOf(" Example@Sender.COM ")
        assertTrue(BlockedSenderRules.matches("example@sender.com", blocked))
        assertTrue(BlockedSenderRules.matches(" EXAMPLE@SENDER.COM ", blocked))
        assertTrue(BlockedSenderRules.matches("Marketing Bot <Example@Sender.com>", blocked))
        assertFalse(BlockedSenderRules.matches("other@sender.com", blocked))
        assertEquals("example@sender.com", BlockedSenderRules.normalize(" Example@Sender.COM "))
    }

    @Test
    fun domainRulesMatchDomainAndSubdomainsWithoutPartialSuffixFalsePositives() {
        val blocked = setOf("@spam.example", "*.bulk.test")
        assertTrue(BlockedSenderRules.matches("alerts@spam.example", blocked))
        assertTrue(BlockedSenderRules.matches("news@mail.spam.example", blocked))
        assertTrue(BlockedSenderRules.matches("Promo <offers@sub.bulk.test>", blocked))
        assertFalse(BlockedSenderRules.matches("user@notspam.example", blocked))
        assertFalse(BlockedSenderRules.matches("user@spam.example.org", blocked))
        assertEquals(setOf("@spam.example"), BlockedSenderRules.matchingRules("alerts@mail.spam.example", blocked))
        assertEquals("@spam.example", BlockedSenderRules.domainRuleFor("Sender <alerts@spam.example>"))
        assertNull(BlockedSenderRules.domainRuleFor("not-an-email"))
    }

    @Test
    fun invalidRulesAreRejected() {
        for (invalid in listOf("", "example", "a@@b.com", "a@b", "a b@c.com", "@localhost", "@.com", "@a", "@-bad.com")) {
            assertFalse("Expected invalid: $invalid", BlockedSenderRules.isValid(invalid))
            try {
                BlockedSenderRules.update(emptySet(), invalid, true)
                throw AssertionError("Expected invalid rule to be rejected: $invalid")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertTrue(BlockedSenderRules.isValid("a@b.com"))
        assertTrue(BlockedSenderRules.isValid("@b.com"))
        assertTrue(BlockedSenderRules.isValid("*.b.com"))
    }

    @Test
    fun selfRulePreventsBlockingOwnAddressOrDomain() {
        assertTrue(BlockedSenderRules.isSelfRule("me@icloud.com", "me@icloud.com"))
        assertTrue(BlockedSenderRules.isSelfRule("@icloud.com", "me@icloud.com"))
        assertFalse(BlockedSenderRules.isSelfRule("other@icloud.com", "me@icloud.com"))
        assertFalse(BlockedSenderRules.isSelfRule("@spam.example", "me@icloud.com"))
    }

    @Test
    fun rulesAreScopedPerAccount() {
        val messages = listOf(
            Message("acc-1", "spam@example.com", 1),
            Message("acc-1", "promo@ads.example", 2),
            Message("acc-2", "spam@example.com", 3),
            Message("acc-1", "friend@example.com", 4),
        )
        val blockedByAccount = mapOf(
            "acc-1" to setOf("spam@example.com", "@ads.example"),
            "acc-2" to emptySet(),
        )
        val visible = BlockedSenderRules.visibleMessages(messages, blockedByAccount, { it.account }, { it.from })
        assertEquals(listOf(3, 4), visible.map { it.id })
    }
}
