package com.shrivatsav.monomail.core.network.provider.imap

import java.util.Properties
import org.junit.Assert.*
import org.junit.Test

class ICloudImapCompatibilityTest {
    private val config = ImapAccountConfig(
        imapHost = "imap.mail.me.com", imapPort = 993, imapSsl = true, imapStartTls = false,
        smtpHost = "smtp.mail.me.com", smtpPort = 587, smtpSsl = false, smtpStartTls = true,
        username = "fixture@icloud.com"
    )

    @Test
    fun onlyExplicitCompatibilityUsesLogin() {
        val normal = Properties()
        config.applyImapAuthenticationProperties(normal, "imaps")
        assertNull(normal.getProperty("mail.imaps.auth.mechanisms"))
        val compat = Properties()
        config.copy(imapLoginCompatibility = true).applyImapAuthenticationProperties(compat, "imaps")
        assertEquals("LOGIN", compat.getProperty("mail.imaps.auth.mechanisms"))
    }

    @Test
    fun compatibilityCannotLeakToOtherHostsOrUnencryptedTransport() {
        val variants = listOf(
            config.copy(imapHost = "imap.mail.me.com.example.org"),
            config.copy(imapHost = "imap.example.org"),
            config.copy(imapSsl = false),
            config.copy(imapStartTls = true),
            config.copy(imapPort = 143),
            config.copy(authMethod = AuthMethod.XOAUTH2)
        )
        for (variant in variants) {
            assertFalse(variant.supportsICloudLoginCompatibility())
            val props = Properties()
            variant.copy(imapLoginCompatibility = true).applyImapAuthenticationProperties(props, "imaps")
            assertNull(props.getProperty("mail.imaps.auth.mechanisms"))
        }
        val props = Properties()
        config.copy(imapLoginCompatibility = true).applyImapAuthenticationProperties(props, "imap")
        assertTrue(props.isEmpty())
    }

    @Test
    fun compatibilityPersistsWithoutChangingAddressOrSmtp() {
        val compat = config.copy(imapLoginCompatibility = true)
        val restored = ImapAccountConfig.fromJson(compat.toJson())
        assertEquals(compat, restored)
        assertEquals(config.username, restored.username)
        assertEquals(buildSmtpProperties(config, config.username), buildSmtpProperties(restored, restored.username))
        val legacy = config.toJson().replace(",\"imapLoginCompatibility\":false", "")
        assertFalse(ImapAccountConfig.fromJson(legacy).imapLoginCompatibility)
    }
}
