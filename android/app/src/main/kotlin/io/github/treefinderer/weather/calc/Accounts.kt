package io.github.treefinderer.weather.calc

/** The website's messages for accounts (`auth.js`), and the ones the app adds. */
object AccountText {
    const val PASSWORD_RULE = "Use at least 10 characters, with upper case, lower case and a digit."
    const val MISMATCH = "Passwords don't match."
    const val NETWORK = "Can't reach the server. Check your connection and try again."
    const val CHECK_EMAIL = "Check your email to confirm your account."
    const val RESENT = "Confirmation email sent."
    const val RESET_SENT = "If an account exists for that email, we've sent a reset link."
    const val PASSWORD_CHANGED = "Password changed."
    const val WRONG_CURRENT = "Current password is incorrect."
    const val UNIT_SAVED = "Saved"
    const val UNIT_FAILED = "Couldn't save the unit. Try again."

    // The app's own, from the design brief.
    const val RESET_LINK = "The link opens the website, where you choose a new password."
    const val ACCOUNT_MAY_EXIST = "Your account may already exist. Check your email before you try again."
    const val PASSWORD_MAY_HAVE_CHANGED = "Your password may have changed. Try both the next time you sign in."

    // On the website the browser itself stops an empty field and says so.
    const val EMAIL_NEEDED = "Enter your email address."
    const val CURRENT_NEEDED = "Enter your current password."
}

/** `passwordProblem` in auth.js: the message for a new password that can't be used, or null. */
fun passwordProblem(password: String, confirm: String): String? = when {
    password.length < 10 || password.none { it in 'A'..'Z' } || password.none { it in 'a'..'z' } || password.none { it in '0'..'9' } ->
        AccountText.PASSWORD_RULE
    password != confirm -> AccountText.MISMATCH
    else -> null
}

/** Stops what the website's email field would. The server has the last word on what an address is. */
fun emailProblem(email: String): String? =
    if (Regex("""[^\s@]+@[^\s@]+""").matches(email)) null else AccountText.EMAIL_NEEDED
