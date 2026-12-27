package com.shrivatsav.monomail.core.network.provider.imap

import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Session
import jakarta.mail.Store
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.security.KeyStore
import java.util.Collections
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

class ICloudImapWireTest {
    @Test
    fun plainRejectionFallsBackToLoginOverVerifiedTls() {
        val tempDir = Files.createTempDirectory("imap-tls-test")
        val keyFile = tempDir.resolve("test.p12")
        val password = "test-app-password"
        val storePassword = "test-keystore-password"
        val keytool = File(System.getProperty("java.home"), "bin/keytool")
        val process = ProcessBuilder(
            keytool.absolutePath, "-genkeypair", "-alias", "test", "-keyalg", "RSA",
            "-keysize", "2048", "-validity", "1", "-dname", "CN=localhost",
            "-ext", "SAN=dns:localhost", "-storetype", "PKCS12",
            "-keystore", keyFile.toString(), "-storepass", storePassword, "-keypass", storePassword
        ).redirectErrorStream(true).start()
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())

            val keyStore = KeyStore.getInstance("PKCS12").apply {
                Files.newInputStream(keyFile).use { load(it, storePassword.toCharArray()) }
            }
            val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore, storePassword.toCharArray())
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
                0, 4, InetAddress.getByName("127.0.0.1")
            ) as SSLServerSocket
            server.soTimeout = 8000

            val authCommands = Collections.synchronizedList(mutableListOf<String>())
            val serverErrors = Collections.synchronizedList(mutableListOf<Throwable>())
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
                            send("* OK [CAPABILITY IMAP4rev1 SASL-IR AUTH=PLAIN] ready")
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
                                        authCommands.add("PLAIN")
                                        send("$tag NO [AUTHENTICATIONFAILED] PLAIN rejected")
                                    }
                                    "LOGIN" -> {
                                        authCommands.add("LOGIN")
                                        if (line.contains("user@icloud.com") && line.contains(password)) {
                                            send("$tag OK Logged in")
                                        } else {
                                            send("$tag NO [AUTHENTICATIONFAILED] Invalid credentials")
                                        }
                                    }
                                    "LOGOUT" -> {
                                        send("* BYE")
                                        send("$tag OK Logout")
                                        break
                                    }
                                    else -> send("$tag OK Done")
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    serverErrors.add(e)
                }
            }

            val config = ImapAccountConfig(
                imapHost = "imap.mail.me.com", imapPort = 993, imapSsl = true, imapStartTls = false,
                smtpHost = "smtp.mail.me.com", smtpPort = 587, smtpSsl = false, smtpStartTls = true,
                username = "user@icloud.com"
            )
            fun openStore(useFallback: Boolean): Store {
                val props = Properties().apply {
                    put("mail.imaps.ssl.socketFactory", clientContext.socketFactory)
                    put("mail.imaps.ssl.checkserveridentity", "true")
                    put("mail.imaps.connectiontimeout", "5000")
                    put("mail.imaps.timeout", "5000")
                }
                config.copy(imapLoginFallback = useFallback).applyImapAuthProperties(props, "imaps")
                return Session.getInstance(props).getStore("imaps")
            }

            try {
                val defaultStore = openStore(false)
                try {
                    defaultStore.connect("localhost", server.localPort, config.username, password)
                    fail("Expected SASL PLAIN rejection")
                } catch (_: AuthenticationFailedException) {
                } finally {
                    defaultStore.close()
                }

                val fallbackStore = openStore(true)
                try {
                    fallbackStore.connect("localhost", server.localPort, config.username, password)
                    assertTrue(fallbackStore.isConnected)
                } finally {
                    fallbackStore.close()
                }

                worker.join(8000)
                assertFalse(worker.isAlive)
                assertTrue(serverErrors.toString(), serverErrors.isEmpty())
                assertEquals(listOf("PLAIN", "LOGIN"), authCommands.toList())
            } finally {
                server.close()
                worker.join(1000)
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
            Files.deleteIfExists(keyFile)
            Files.deleteIfExists(tempDir)
        }
    }
}
