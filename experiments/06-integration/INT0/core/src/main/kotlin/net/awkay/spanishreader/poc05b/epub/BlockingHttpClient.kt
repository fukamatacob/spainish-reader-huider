package net.awkay.spanishreader.poc05b.epub

import org.readium.r2.shared.util.DebugError
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.shared.util.http.HttpError
import org.readium.r2.shared.util.http.HttpRequest
import org.readium.r2.shared.util.http.HttpStreamResponse

/**
 * Readium can fetch resources outside the EPUB container. Import must not make
 * unapproved network requests, so every attempt is counted and refused.
 */
internal class BlockingHttpClient : HttpClient {
    var attempts: Int = 0
        private set

    override suspend fun stream(request: HttpRequest): Try<HttpStreamResponse, HttpError> {
        attempts += 1
        return Try.failure(
            HttpError.Unreachable(
                DebugError("Network access is disabled during EPUB import: ${request.url}")
            )
        )
    }
}
