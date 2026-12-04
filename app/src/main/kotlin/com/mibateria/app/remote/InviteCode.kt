package com.mibateria.app.remote

/** The text inside the sharing QR. It can also be copied and pasted when scanning is not possible. */
object InviteCode {
    private const val PREFIX = "mibateria://invite/"
    private val TOKEN = Regex("[0-9a-f]{64}")

    fun encode(token: String) = PREFIX + token

    /** The invite token in [text] (a full link or just the token), or null when it is not one of ours. */
    fun parse(text: String): String? =
        text.trim().removePrefix(PREFIX).lowercase().takeIf { TOKEN.matches(it) }
}
