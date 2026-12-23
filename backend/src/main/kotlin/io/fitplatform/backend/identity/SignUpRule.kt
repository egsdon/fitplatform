package io.fitplatform.backend.identity

import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.mail.Mailer
import io.fitplatform.contracts.validation.Validation
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Who may make an account without an invite code: anyone where no emails are listed (development, tests), or where
 * sign-up is open and emails can be confirmed; otherwise the listed emails only.
 */
@Component
class SignUpRule(props: SecurityProperties, mailer: Mailer) {
    private val listed = props.allowedEmails.map(Validation::normalizeEmail).filter { it.isNotEmpty() }

    val open: Boolean = listed.isEmpty() || (props.openSignUp && mailer.on)

    init {
        if (props.openSignUp && !mailer.on) LoggerFactory.getLogger(javaClass).warn("OPEN_SIGN_UP needs the MAIL_ settings; sign-up stays closed")
    }

    /** The owner and whoever they listed by name. */
    fun lists(email: String): Boolean = email in listed

    fun lets(email: String): Boolean = open || email in listed
}
