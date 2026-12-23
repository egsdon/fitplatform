package io.fitplatform.backend.mail

import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.event.EventListener
import org.springframework.mail.MailException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.stereotype.Component

/** An SMTP server and an account on it (docs/06-your-part.md, item 9). Without [host], no email is sent. */
@ConfigurationProperties("fitplatform.mail")
data class MailProperties(
    val host: String = "",
    val port: Int = 587,
    val user: String = "",
    val password: String = "",
    /** The sender's address; [user] when empty. */
    val from: String = "",
    /** Off only for a test server on this computer: the password and the codes would travel in the clear. */
    val starttls: Boolean = true,
)

/** Sends plain-text emails. Not a JavaMailSender bean: the health check would then fail whenever the mail server does. */
@Component
class Mailer(private val props: MailProperties) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Whether this server can send email at all. */
    val on: Boolean = props.host.isNotBlank()

    private val sender by lazy {
        JavaMailSenderImpl().apply {
            host = props.host
            port = props.port
            defaultEncoding = "UTF-8"
            if (props.user.isNotBlank()) {
                username = props.user
                // Google shows its app passwords in groups of four; the spaces aren't part of them.
                password = if (props.host.endsWith("gmail.com")) props.password.filterNot(Char::isWhitespace) else props.password
            }
            javaMailProperties.putAll(
                mapOf(
                    "mail.smtp.auth" to props.user.isNotBlank().toString(),
                    "mail.smtp.starttls.enable" to props.starttls.toString(),
                    "mail.smtp.starttls.required" to props.starttls.toString(),
                    "mail.smtp.connectiontimeout" to TIMEOUT_MS,
                    "mail.smtp.timeout" to TIMEOUT_MS,
                    "mail.smtp.writetimeout" to TIMEOUT_MS,
                ),
            )
        }
    }

    /** False when the mail server didn't take it. The address and the text stay out of the log. */
    fun send(to: String, subject: String, text: String): Boolean {
        check(on) { "Email isn't set up" }
        return try {
            sender.send(
                SimpleMailMessage().also {
                    it.from = props.from.ifBlank { props.user }
                    it.setTo(to)
                    it.subject = subject
                    it.text = text
                },
            )
            true
        } catch (e: MailException) {
            log.warn("An email couldn't be sent: {}", e.javaClass.simpleName)
            false
        }
    }

    /** Says once in the log whether the settings work, for whoever just entered them (infra/server/mail.sh). */
    @EventListener(ApplicationReadyEvent::class)
    fun sayWhetherItWorks() {
        if (!on) return log.info("Email: off")
        Thread.startVirtualThread {
            val problem = runCatching { sender.testConnection() }.exceptionOrNull()
            if (problem == null) log.info("Email: ready") else log.warn("Email: the mail server refused: {}", problem.javaClass.simpleName)
        }
    }

    private companion object {
        const val TIMEOUT_MS = "10000"
    }
}
