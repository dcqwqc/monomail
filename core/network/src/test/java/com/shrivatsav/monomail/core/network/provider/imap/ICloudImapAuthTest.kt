package com.shrivatsav.monomail.core.network.provider.imap

import java.util.Properties
import org.junit.Assert.*
import org.junit.Test

class ICloudImapAuthTest {
    private val icloudConfig = ImapAccountConfig(
        imapHost = "imap.mail.me.com", imapPort = 993, imapSsl = true, imapStartTls = false,
        smtpHost = "smtp.mail.me.com", smtpPort = 587, smtpSsl = false, smtpStartTls = true,
        username = "user@icloud.com"
    )

    @Test
    fun onlyExplicitFallbackUsesLogin() {
        val normal = Properties()
        icloudConfig.applyImapAuthProperties(normal, "imaps")
        assertNull(normal.getProperty("mail.imaps.auth.mechanisms"))

        val fallback = Properties()
        icloudConfig.copy(imapLoginFallback = true).applyImapAuthProperties(fallback, "imaps")
        assertEquals("LOGIN", fallback.getProperty("mail.imaps.auth.mechanisms"))
    }

    @Test
    fun fallbackTrimsHostWhitespace() {
        val padded = icloudConfig.copy(imapHost = " imap.mail.me.com ", imapLoginFallback = true)
        assertTrue(padded.supportsICloudLoginFallback())
        val props = Properties()
        padded.applyImapAuthProperties(props, "imaps")
        assertEquals("LOGIN", props.getProperty("mail.imaps.auth.mechanisms"))
    }

    @Test
    fun fallbackDoesNotApplyToOtherHostsOrNonTls() {
        val variants = listOf(
            icloudConfig.copy(imapHost = "imap.mail.me.com.example.org"),
            icloudConfig.copy(imapHost = "imap.example.org"),
            icloudConfig.copy(imapSsl = false),
            icloudConfig.copy(imapStartTls = true),
            icloudConfig.copy(imapPort = 143),
            icloudConfig.copy(authMethod = AuthMethod.XOAUTH2)
        )
        for (variant in variants) {
            assertFalse(variant.supportsICloudLoginFallback())
            val props = Properties()
            variant.copy(imapLoginFallback = true).applyImapAuthProperties(props, "imaps")
            assertNull(props.getProperty("mail.imaps.auth.mechanisms"))
        }
        val plainProps = Properties()
        icloudConfig.copy(imapLoginFallback = true).applyImapAuthProperties(plainProps, "imap")
        assertTrue(plainProps.isEmpty())
    }

    @Test
    fun fallbackPersistsWithoutChangingSmtpProperties() {
        val fallback = icloudConfig.copy(imapLoginFallback = true)
        val restored = ImapAccountConfig.fromJson(fallback.toJson())
        assertEquals(fallback, restored)
        assertEquals(icloudConfig.username, restored.username)
        assertEquals(
            buildSmtpProperties(icloudConfig, icloudConfig.username),
            buildSmtpProperties(restored, restored.username)
        )
        val legacyJson = icloudConfig.toJson().replace(",\"imapLoginFallback\":false", "")
        assertFalse(ImapAccountConfig.fromJson(legacyJson).imapLoginFallback)
    }

    @Test
    fun icloudPresetMatchesAppleDomainsOnly() {
        for (input in listOf("iCloud", "user@icloud.com", "USER@ME.COM", "user@mac.com", "imap.mail.me.com")) {
            val preset = ImapAccountConfig.presetForHost(input)
            assertNotNull(input, preset)
            assertEquals("imap.mail.me.com", preset?.imapHost)
            assertEquals(993, preset?.imapPort)
            assertTrue(preset?.imapSsl == true)
            assertFalse(preset?.imapStartTls == true)
            assertEquals("smtp.mail.me.com", preset?.smtpHost)
            assertEquals(587, preset?.smtpPort)
            assertFalse(preset?.smtpSsl == true)
            assertTrue(preset?.smtpStartTls == true)
        }
        for (nonApple in listOf("user@acme.com", "user@home.com", "user@macbook.com")) {
            assertNull(nonApple, ImapAccountConfig.presetForHost(nonApple))
        }
    }
}
