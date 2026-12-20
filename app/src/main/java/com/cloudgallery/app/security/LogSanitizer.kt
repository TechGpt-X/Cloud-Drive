package com.cloudgallery.app.security

object LogSanitizer {
    private val bearerRegex = Regex("(?i)(Authorization\\s*[:=]\\s*Bearer\\s+)[^\\s,;\"']+")
    private val oauthTokenRegex = Regex("(?i)\\b(ya29\\.[A-Za-z0-9\\-_\\.]+|1//[A-Za-z0-9\\-_]+)\\b")
    private val jsonTokenRegex = Regex("(?i)(\"(?:access_token|refresh_token|id_token|client_secret|token)\"\\s*:\\s*\")([^\"]+)(\")")
    private val queryTokenRegex = Regex("(?i)([?&](?:access_token|token|key|auth)=)([^&\\s]+)")
    private val emailRegex = Regex("\\b([A-Za-z0-9._%+-]{1,3})[A-Za-z0-9._%+-]*(@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})\\b")

    fun sanitize(raw: String, maskEmails: Boolean = true): String {
        var out = raw
        out = bearerRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = oauthTokenRegex.replace(out, "[REDACTED_TOKEN]")
        out = jsonTokenRegex.replace(out) { "${it.groupValues[1]}[REDACTED]${it.groupValues[3]}" }
        out = queryTokenRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        if (maskEmails) {
            out = emailRegex.replace(out) { "${it.groupValues[1]}***${it.groupValues[2]}" }
        }
        return out
    }
}
