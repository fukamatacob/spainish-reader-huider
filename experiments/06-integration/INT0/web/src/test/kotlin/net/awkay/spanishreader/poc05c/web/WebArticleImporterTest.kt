package net.awkay.spanishreader.poc05c.web

import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.poc05a.document.EncodingKind
import okhttp3.Dns
import org.junit.Assert.*
import org.junit.Test

class WebArticleImporterTest {
    @Test fun kleadKeepsArticleParagraphsAndExcludesNavigationAndScript() = runBlocking {
        val html = """
            <html><head><title>La estación</title></head><body>
            <nav>Guía del sitio y enlaces</nav><main><article><h1>La estación</h1>
            <p>En la estación de la ciudad, los viajeros esperan el primer tren del día. El café está listo y los anuncios informan sobre el nuevo horario.</p>
            <p>María compró el billete 🎫 para visitar a su familia. La línea cruza dos valles y llega temprano a un pueblo junto al río.</p>
            <p>El próximo sábado los trabajadores limpiarán los andenes y pondrán nuevos carteles para explicar las rutas.</p>
            <script>private_script_marker()</script></article></main></body></html>
        """.trimIndent()
        val url = "https://example.com/articulo?private=ignored#section"
        val importer = WebArticleImporter(WebFetcher {
            WebFetchResult.Success(url, url, 200, "text/html", html, EncodingKind.UTF_8, false, false, html.length, emptyList())
        })
        val result = importer.fetch(url) as ArticleResult.Ready
        assertTrue(result.text.contains("café"))
        assertTrue(result.text.contains("🎫"))
        assertTrue(result.text.contains("\n\nMaría"))
        assertFalse(result.text.contains("private_script_marker"))
        assertFalse(result.text.contains("Guía del sitio"))
        assertEquals("Web · example.com", result.sourceName)
    }

    @Test fun aPageWithoutAnArticleDoesNotBecomeAResult() = runBlocking {
        val url = "https://example.com/empty"
        val importer = WebArticleImporter(WebFetcher {
            WebFetchResult.Success(url, url, 200, "text/html", "<html><body></body></html>",
                EncodingKind.UTF_8, false, false, 26, emptyList())
        })
        assertTrue(importer.fetch(url) is ArticleResult.Failed)
    }

    @Test fun specialPurposeAddressesBlockTheEntireDnsAnswer() {
        val public = InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))
        for (special in listOf("192.88.99.2", "2001:2::1", "3fff::1", "5f00::1")) {
            val answer = InetAddress.getByName(special)
            assertThrows(special, UnknownHostException::class.java) {
                PublicDns(Dns { listOf(public, answer) }).lookup("example.com")
            }
        }
        val mapped = java.net.Inet6Address.getByAddress(null,
            byteArrayOf(0,0,0,0,0,0,0,0,0,0,-1,-1,8,8,8,8), -1)
        assertThrows(UnknownHostException::class.java) {
            PublicDns(Dns { listOf(public, mapped) }).lookup("example.com")
        }
    }

    @Test fun policyRejectsPrivateMixedAnswersAndUnsafeRedirects() {
        val policy = WebUrlPolicy()
        for (url in listOf("https://8.8.8.8/", "https://2130706433/", "https:////example.com/", "https://[::1]/", "https://@example.com/", "http://example.com/")) {
            assertTrue(url, policy.parse(url) is WebUrlPolicy.Result.Rejected)
        }
        val starting = (policy.parse("https://example.com/") as WebUrlPolicy.Result.Accepted).url
        assertTrue(policy.resolveRedirect(starting, "//@example.net/") is WebUrlPolicy.Result.Rejected)
        assertTrue(policy.resolveRedirect(starting, "//127.0.0.1/") is WebUrlPolicy.Result.Rejected)
        val public = InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))
        val privateAddress = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))
        assertThrows(UnknownHostException::class.java) {
            PublicDns(Dns { listOf(public, privateAddress) }).lookup("example.com")
        }
        assertEquals(listOf(public), PublicDns(Dns { listOf(public) }).lookup("example.com"))
    }
}
