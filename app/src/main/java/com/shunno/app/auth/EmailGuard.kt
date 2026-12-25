package com.shunno.app.auth

// Client-side email guard rules. Keep these in sync with the web app,
// the server guard (/api/otp-guard) and public.shunno_otp_guard.
object EmailGuard {
    const val GUARD_URL = "https://shunno-delta.vercel.app/api/otp-guard"

    data class Result(val ok: Boolean, val reason: String = "ok", val message: String = "")

    private val EMAIL_RE = Regex(
        "^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$",
        RegexOption.IGNORE_CASE
    )

    private val TYPO_DOMAINS = setOf(
        "gmail.con", "gmail.cm", "gmail.comm", "gmail.cim", "gmail.cpm", "gmail.c0m", "gmail.co",
        "gmial.com", "gmil.com", "gmai.com", "gmaill.com", "gmail.om", "gmal.com", "gnail.com", "gmail.net",
        "yahoo.con", "yahoo.cm", "yahoo.comm", "yahoo.cim", "yahoo.c0m", "yahooo.com", "yaho.com", "yahoo.net",
        "hotmail.con", "hotmail.cm", "hotmail.comm", "hotmail.cim", "hotmial.com", "hotmal.com",
        "outlook.con", "outlook.cm", "outlook.comm", "outlok.com", "outloo.com",
        "icloud.con", "icloud.comm", "icloud.cm", "live.con", "live.comm", "protonmail.con"
    )

    private val DISPOSABLE_DOMAINS = setOf(
        "mailinator.com", "mailinator.net", "mailinator.org", "maildrop.cc",
        "tempmail.com", "tempmail.net", "temp-mail.org", "temp-mail.io", "tempmailo.com", "tempr.email",
        "10minutemail.com", "10minutemail.net", "10minutemail.org", "20minutemail.com", "minuteinbox.com",
        "guerrillamail.com", "guerrillamail.net", "guerrillamail.org", "guerrillamail.de", "sharklasers.com", "grr.la",
        "yopmail.com", "yopmail.fr", "yopmail.net", "yopmail.org", "throwawaymail.com",
        "trashmail.com", "trashmail.net", "dispostable.com", "mailnesia.com", "getnada.com", "nada.email",
        "mintemail.com", "mailcatch.com", "spamgourmet.com", "mytemp.email", "mytemp-mail.com",
        "discard.email", "fakeinbox.com", "mohmal.com", "emailondeck.com", "inboxkitten.com",
        "mail.tm", "mail.gw", "mail.td", "1secmail.com", "1secmail.net", "1secmail.org", "moakt.com",
        "burner.kiwi", "mailpoof.com", "spamfree24.org", "spam4.me", "mailsac.com", "mail7.io",
        "tempmailaddress.com", "tempinbox.com", "emailfake.com", "generator.email", "luxusmail.org",
        "mailforspam.com", "internxt.com", "fexbox.org", "fex.net", "tempmail.plus", "smailpro.com"
    )

    private const val MSG_INVALID =
        "Email address thik nai. Check kore abar try korun.\n(Enter a valid email address.)"
    private const val MSG_TYPO =
        "Email er domain e bhul ache. Check kore abar try korun.\n(Check your email domain.)"
    private const val MSG_DISPOSABLE =
        "Disposable email use kora jabe na. Real email din.\n(Disposable email is not allowed.)"
    const val MSG_DELETED =
        "Ei email er account delete kora hoyeche. Onno email diye try korun.\n(This account was deleted. Use another email.)"
    const val MSG_COOLDOWN =
        "Notun code 15 minute por pathano jabe. Agey paoa code ekhane din.\n(Wait 15 minutes for a new code. Enter the code you already got.)"
    const val MSG_DAILY =
        "Aaj er 4 ta code pathano shesh. Agamikal abar try korun.\n(Daily limit of 4 codes is over. Try again tomorrow.)"
    const val MSG_NETWORK =
        "Internet connection check kore abar try korun.\n(Check your internet and try again.)"
    const val MSG_GUARD_DOWN =
        "Email check holo na. Ektu por abar try korun.\n(Email check failed. Try again.)"

    fun validate(email: String): Result {
        val value = email.trim().lowercase()
        if (!EMAIL_RE.matches(value)) return Result(false, "invalid_format", MSG_INVALID)
        val domain = value.substringAfterLast("@")
        if (TYPO_DOMAINS.contains(domain)) return Result(false, "typo_domain", MSG_TYPO)
        if (DISPOSABLE_DOMAINS.any { domain == it || domain.endsWith(".$it") }) {
            return Result(false, "disposable", MSG_DISPOSABLE)
        }
        return Result(true)
    }
}
