package com.shrivatsav.monomail.core.data.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedSenderRulesTest {
    @Test
    fun matchingIgnoresAddressCaseAndWhitespace() {
        val blocked = setOf(BlockedSenderRules.normalize(" Example@Sender.COM "))
        assertTrue(BlockedSenderRules.matches("example@sender.com", blocked))
        assertTrue(BlockedSenderRules.matches(" EXAMPLE@SENDER.COM ", blocked))
        assertFalse(BlockedSenderRules.matches("other@sender.com", blocked))
    }

    @Test
    fun invalidAddressesCannotBeBlocked() {
        assertFalse(BlockedSenderRules.isValid(""))
        assertFalse(BlockedSenderRules.isValid("example"))
        assertFalse(BlockedSenderRules.isValid("a@@b.com"))
        assertFalse(BlockedSenderRules.isValid("a@b"))
        assertTrue(BlockedSenderRules.isValid("a@b.com"))
    }

    @Test
    fun unblockingLeavesOtherSendersUntouched() {
        val first = BlockedSenderRules.normalize("First@Example.com")
        val second = BlockedSenderRules.normalize("Second@Example.com")
        val afterUnblock = setOf(first, second) - first
        assertFalse(BlockedSenderRules.matches("first@example.com", afterUnblock))
        assertTrue(BlockedSenderRules.matches("second@example.com", afterUnblock))
    }
}
