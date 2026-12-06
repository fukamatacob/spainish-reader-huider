package net.awkay.spanishreader.poc05c.web

import com.prof18.klead.Klead
import com.prof18.klead.KleadOptions
import com.prof18.klead.KleadOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.poc05a.document.ImportLimits
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor
import kotlin.coroutines.cancellation.CancellationException

sealed interface ArticleResult {
    class Ready(val title: String, val text: String, val sourceName: String) : ArticleResult
    data class Failed(val message: String) : ArticleResult
}

class WebArticleImporter(private val fetcher: WebFetcher = OkHttpWebFetcher()) {
    suspend fun fetch(url: String): ArticleResult = withTimeoutOrNull(30_000L) {
        try {
            when (val result = fetcher.fetch(url)) {
                is WebFetchResult.Failure -> ArticleResult.Failed(message(result.error.code))
                is WebFetchResult.Success -> extract(result)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ArticleResult.Failed("Could not extract a readable article.")
        }
    } ?: ArticleResult.Failed("Article request timed out. Try again.")

    private suspend fun extract(result: WebFetchResult.Success): ArticleResult = withContext(Dispatchers.Default) {
        val url = result.finalUrl.toHttpUrlOrNull()
            ?: return@withContext ArticleResult.Failed("The article address is invalid.")
        val parsed = Klead.parseHtml(result.html, url.newBuilder().query(null).fragment(null).build().toString(),
            KleadOptions(outputs = setOf(KleadOutput.HTML)))
        val article = Jsoup.parseBodyFragment(parsed.content.html.orEmpty())
        article.select("script, style, form, iframe, nav, noscript, img, svg").remove()
        val text = buildString {
            article.body().traverse(object : NodeVisitor {
                override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                    when {
                        node is TextNode -> append(node.wholeText.replace(Regex("\\s+"), " "))
                        node is Element && (node.isBlock || node.normalName() == "br") -> append('\n')
                    }
                }
                override fun tail(node: org.jsoup.nodes.Node, depth: Int) {
                    if (node is Element && node.isBlock) append('\n')
                }
            })
        }.lineSequence().map(String::trim).filter(String::isNotEmpty).joinToString("\n\n")
        val wall = WebWallDetector.classify(result.html, text)
        val limits = ImportLimits()
        when {
            wall == WebWallDetector.Kind.EXPLICIT_GATE ||
                (wall == WebWallDetector.Kind.CREDENTIAL_FORM && text.length < 1200) ->
                ArticleResult.Failed("This page requires access or sign-in.")
            text.isBlank() -> ArticleResult.Failed("No readable article was found on this page.")
            text.length > limits.maxChars || text.toByteArray().size > limits.maxBytes ->
                ArticleResult.Failed("This article is too large to import.")
            else -> ArticleResult.Ready(parsed.metadata.title?.trim().orEmpty().ifBlank { url.host }, text, "Web · ${url.host}")
        }
    }

    private fun message(code: String): String = when {
        code == "HTTPS_REQUIRED" -> "Enter an absolute HTTPS article URL."
        code.contains("PRIVATE") || code == "IP_LITERAL" || code.contains("BLOCKED") ->
            "This website destination is blocked. Use a public HTTPS website."
        code == "INCOMPLETE_ARTICLE" -> "The website returned an incomplete article."
        code.contains("LARGE") -> "This article is too large to import."
        code.contains("TIMEOUT") -> "Article request timed out. Try again."
        code.contains("TYPE") || code.contains("ENCOD") -> "This page format or encoding is unsupported."
        code.contains("URL") || code.contains("REDIRECT") -> "The article URL or redirect is unsupported."
        else -> "Could not download the article. Check the website and connection."
    }
}
