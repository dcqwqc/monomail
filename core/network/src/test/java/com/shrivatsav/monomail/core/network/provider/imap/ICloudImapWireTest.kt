package com.shrivatsav.monomail.core.network.provider.imap

import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Session
import java.nio.file.Files
import java.security.KeyStore
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.TrustManagerFactory
import org.junit.Assert.*
import org.junit.Test
import kotlin.concurrent.thread

class ICloudImapWireTest {
    @Test
    fun plainRejectionAndLoginCompatibilityOverVerifiedTls() {
        val temp = Files.createTempDirectory("imap-test")
        val keyFile = temp.resolve("fixture.p12")
        val fixtureSecret = "fixture-only"
        val keyPassword = "fixture-store-password"
        val keytool = java.io.File(System.getProperty("java.home"), "bin/keytool")
        val process = ProcessBuilder(
            keytool.absolutePath, "-genkeypair", "-alias", "fixture", "-keyalg", "RSA",
            "-keysize", "2048", "-validity", "1", "-dname", "CN=localhost",
            "-ext", "SAN=dns:localhost", "-storetype", "PKCS12",
            "-keystore", keyFile.toString(), "-storepass", keyPassword, "-keypass", keyPassword
        ).redirectErrorStream(true).start()
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                Files.newInputStream(keyFile).use { load(it, keyPassword.toCharArray()) }
            }
            val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore, keyPassword.toCharArray())
            }
            val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore)
            }
            val serverContext = SSLContext.getInstance("TLS").apply {
                init(keyManagers.keyManagers, null, null)
            }
            val clientContext = SSLContext.getInstance("TLS").apply {
                init(null, trustManagers.trustManagers, null)
            }
            val server = serverContext.serverSocketFactory.createServerSocket(
                0, 4, java.net.InetAddress.getByName("127.0.0.1")
            ) as SSLServerSocket
            server.soTimeout = 8000
            val commands = java.util.Collections.synchronizedList(mutableListOf<String>())
            val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
            val worker = thread(isDaemon = true) {
                try {
                    repeat(2) {
                        server.accept().use { socket ->
                            socket.soTimeout = 6000
                            val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                            val output = socket.getOutputStream().bufferedWriter(Charsets.US_ASCII)
                            fun send(line: String) {
                                output.write(line + "\r\n")
                                output.flush()
                            }
                            send("* OK [CAPABILITY IMAP4rev1 SASL-IR AUTH=PLAIN] fixture")
                            while (true) {
                                val line = input.readLine() ?: break
                                val tag = line.substringBefore(' ')
                                val verb = line.substringAfter(' ').substringBefore(' ').uppercase()
                                when (verb) {
                                    "CAPABILITY" -> {
                                        send("* CAPABILITY IMAP4rev1 SASL-IR AUTH=PLAIN")
                                        send("$tag OK Capability")
                                    }
                                    "AUTHENTICATE" -> {
                                        commands.add("PLAIN")
                                        send("$tag NO [AUTHENTICATIONFAILED] Fixture rejects PLAIN")
                                    }
                                    "LOGIN" -> {
                                        commands.add("LOGIN")
                                        if (line.contains("fixture@icloud.com") && line.contains(fixtureSecret))
                                            send("$tag OK Logged in")
                                        else send("$tag NO [AUTHENTICATIONFAILED] Fixture credentials rejected")
                                    }
                                    "LOGOUT" -> {
                                        send("* BYE")
                                        send("$tag OK Logout")
                                        break
                                    }
                                    else -> send("$tag OK Fixture")
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    errors.add(e)
                }
            }
            val config = ImapAccountConfig(
                imapHost = "imap.mail.me.com", imapPort = 993, imapSsl = true, imapStartTls = false,
                smtpHost = "smtp.mail.me.com", smtpPort = 587, smtpSsl = false, smtpStartTls = true,
                username = "fixture@icloud.com"
            )
            fun store(compatibility: Boolean): jakarta.mail.Store {
                val props = Properties().apply {
                    put("mail.imaps.ssl.socketFactory", clientContext.socketFactory)
                    put("mail.imaps.ssl.checkserveridentity", "true")
                    put("mail.imaps.connectiontimeout", "5000")
                    put("mail.imaps.timeout", "5000")
                }
                config.copy(imapLoginCompatibility = compatibility)
                    .applyImapAuthenticationProperties(props, "imaps")
                return Session.getInstance(props).getStore("imaps")
            }
            try {
                val normal = store(false)
                try {
                    normal.connect("localhost", server.localPort, config.username, fixtureSecret)
                    fail("Fixture must reject SASL PLAIN")
                } catch (_: AuthenticationFailedException) {
                } finally {
                    normal.close()
                }
                val compat = store(true)
                try {
                    compat.connect("localhost", server.localPort, config.username, fixtureSecret)
                    assertTrue(compat.isConnected)
                } finally {
                    compat.close()
                }
                worker.join(8000)
                assertFalse(worker.isAlive)
                assertTrue(errors.toString(), errors.isEmpty())
                assertEquals(listOf("PLAIN", "LOGIN"), commands.toList())
            } finally {
                server.close()
                worker.join(1000)
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
            Files.deleteIfExists(keyFile)
            Files.deleteIfExists(temp)
        }
    }
}
