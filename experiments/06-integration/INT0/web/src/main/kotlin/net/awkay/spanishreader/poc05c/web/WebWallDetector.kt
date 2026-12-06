package net.awkay.spanishreader.poc05c.web

/**
 * Conservative detection of login/paywall screens. A credential form alone is
 * not enough to reject an article page: many publications include a login modal
 * in the page chrome. The importer rejects a credential form only when Klead
 * also extracted too little article text.
 */
internal object WebWallDetector {
    enum class Kind { NONE, CREDENTIAL_FORM, EXPLICIT_GATE }

    private val passwordInput = Regex(
        "<input[^>]+type\\s*=\\s*[\"']?password",
        RegexOption.IGNORE_CASE,
    )
    private val loginForm = Regex(
        "<form[^>]+(?:login|signin|sign-in|auth|acceso|entrar)",
        RegexOption.IGNORE_CASE,
    )
    private val gatePhrases = listOf(
        "paywall",
        "subscribe to continue",
        "log in to continue",
        "sign in to continue",
        "suscríbete para continuar",
        "suscribete para continuar",
        "inicia sesión para continuar",
        "inicia sesion para continuar",
        "contenido exclusivo para suscriptores",
    )

    fun classify(html: String, markdown: String): Kind {
        val explicitGate = markdown.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .any { line ->
                if (line.length > 200) return@any false
                gatePhrases.any { phrase ->
                    line.equals(phrase, ignoreCase = true) ||
                        (phrase != "paywall" &&
                            (line.startsWith("$phrase ", ignoreCase = true) ||
                                line.startsWith("$phrase:", ignoreCase = true))) ||
                        (phrase == "paywall" &&
                            (line.startsWith("paywall:", ignoreCase = true) ||
                                line.startsWith("paywall.", ignoreCase = true)))
                }
            }
        if (explicitGate) return Kind.EXPLICIT_GATE
        if (passwordInput.containsMatchIn(html) || loginForm.containsMatchIn(html)) {
            return Kind.CREDENTIAL_FORM
        }
        return Kind.NONE
    }
}
