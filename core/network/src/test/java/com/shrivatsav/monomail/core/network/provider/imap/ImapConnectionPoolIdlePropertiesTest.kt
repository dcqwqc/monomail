package com.shrivatsav.monomail.core.network.provider.imap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImapConnectionPoolIdlePropertiesTest {
    @Test
    fun dedicatedIdlePropertiesEnableSocketChannelsAndKeepICloudLoginFallback() {
        val config = ImapAccountConfig(
            imapHost = "imap.mail.me.com",
            imapPort = 993,
            imapSsl = true,
            imapStartTls = false,
            smtpHost = "smtp.mail.me.com",
            smtpPort = 587,
            smtpSsl = false,
            smtpStartTls = true,
            username = "user@icloud.com",
            imapLoginFallback = true
        )
        val pool = ImapConnectionPool(
            config = config,
            credentialProvider = { "app-specific-password" }
        )

        val standardProps = pool.buildStoreProperties()
        assertEquals("10000", standardProps["mail.imaps.timeout"])
        assertNull(standardProps["mail.imaps.usesocketchannels"])
        assertEquals("LOGIN", standardProps["mail.imaps.auth.mechanisms"])

        val idleProps = pool.buildStoreProperties(timeoutMs = 20_000, socketChannels = true)
        assertEquals("20000", idleProps["mail.imaps.timeout"])
        assertEquals("true", idleProps["mail.imaps.usesocketchannels"])
        assertEquals("LOGIN", idleProps["mail.imaps.auth.mechanisms"])
    }
}
