package net.awkay.spanishreader.poc05b.epub

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubContainerInspectorTest {
    private val opf = """<?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Inspector</dc:title><dc:language>es</dc:language>
            <meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>
          </metadata>
          <manifest>
            <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
            <item id="font" href="Fonts/font.otf" media-type="font/otf"/>
            <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
          </manifest>
          <spine><itemref idref="ch1"/></spine>
        </package>""".trimIndent()

    private val container = """<?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>""".trimIndent()

    private val chapter = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body><h1>Capítulo</h1></body></html>"

    private fun nav(depth: Int, extra: String = ""): String {
        val open = (1..depth).joinToString("") { "<ol><li><a href=\"ch1.xhtml\">n$it</a>" }
        val close = "</li></ol>".repeat(depth)
        return "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">" +
            "<body><nav epub:type=\"toc\">$open$extra$close</nav></body></html>"
    }

    private fun epub(
        navXml: String = nav(1),
        encryption: String? = null,
        fontBytes: ByteArray? = null,
        opfXml: String = opf,
    ): File {
        val file = Files.createTempFile("poc05b-inspector-", ".epub").toFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("mimetype", "application/epub+zip".toByteArray())
            put("META-INF/container.xml", container.toByteArray())
            put("OEBPS/content.opf", opfXml.toByteArray())
            put("OEBPS/ch1.xhtml", chapter.toByteArray())
            put("OEBPS/nav.xhtml", navXml.toByteArray())
            if (encryption != null) put("META-INF/encryption.xml", encryption.toByteArray())
            if (fontBytes != null) put("OEBPS/Fonts/font.otf", fontBytes)
        }
        return file
    }

    private fun failureCode(file: File, limits: EpubLimits = EpubLimits()): String =
        when (val result = EpubContainerInspector.inspect(file, limits)) {
            is PreflightResult.Failure -> result.error.code
            is PreflightResult.Success -> error("expected failure, got success")
        }

    @Test
    fun duplicateManifestIdIsRejected() {
        val duplicate = opf.replace(
            "<item id=\"font\" href=\"Fonts/font.otf\" media-type=\"font/otf\"/>",
            "<item id=\"font\" href=\"Fonts/font.otf\" media-type=\"font/otf\"/>" +
                "<item id=\"font\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\"/>",
        )
        assertEquals("DUPLICATE_MANIFEST_ID", failureCode(epub(opfXml = duplicate)))
    }

    @Test
    fun prefixedEncryptionDataIsRejected() {
        val encryption = """<?xml version="1.0" encoding="UTF-8"?>
            <enc:encryption xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes256-cbc"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/ch1.xhtml"/></enc:CipherData>
              </enc:EncryptedData>
            </enc:encryption>""".trimIndent()
        assertEquals("DRM_UNSUPPORTED", failureCode(epub(encryption = encryption)))
    }

    @Test
    fun validFontObfuscationIsAllowedButMissingSpineIsNot() {
        val encryption = """<?xml version="1.0" encoding="UTF-8"?>
            <enc:encryption xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/Fonts/font.otf"/></enc:CipherData>
              </enc:EncryptedData>
            </enc:encryption>""".trimIndent()
        val file = epub(encryption = encryption, fontBytes = byteArrayOf(1, 2, 3))
        assertTrue(EpubContainerInspector.inspect(file, EpubLimits()) is PreflightResult.Success)
    }

    @Test
    fun fontObfuscationWithMissingTargetIsRejected() {
        val encryption = """<?xml version="1.0" encoding="UTF-8"?>
            <enc:encryption xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/Fonts/font.otf"/></enc:CipherData>
              </enc:EncryptedData>
            </enc:encryption>""".trimIndent()
        assertEquals("DRM_UNSUPPORTED", failureCode(epub(encryption = encryption)))
    }

    @Test
    fun encryptionChildWithForeignNamespaceIsRejected() {
        val encryption = """<?xml version="1.0" encoding="UTF-8"?>
            <enc:encryption xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <EncryptionMethod xmlns="urn:foreign" Algorithm="http://www.idpf.org/2008/embedding"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/Fonts/font.otf"/></enc:CipherData>
              </enc:EncryptedData>
            </enc:encryption>""".trimIndent()
        assertEquals("DRM_UNSUPPORTED", failureCode(epub(encryption = encryption, fontBytes = byteArrayOf(1))))
    }

    @Test
    fun fontObfuscationCannotCoverAnXhtmlSpineResource() {
        val encryption = """<?xml version="1.0" encoding="UTF-8"?>
            <enc:encryption xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/ch1.xhtml"/></enc:CipherData>
              </enc:EncryptedData>
            </enc:encryption>""".trimIndent()
        assertEquals("DRM_UNSUPPORTED", failureCode(epub(encryption = encryption)))
    }

    @Test
    fun deepNavigationIsRejectedBeforeReadiumParsing() {
        assertEquals(
            "TOC_TOO_DEEP",
            failureCode(epub(navXml = nav(4)), EpubLimits(maxTocDepth = 2)),
        )
    }

    @Test
    fun oversizedNavigationIsRejectedByActualByteLimit() {
        assertEquals(
            "TOC_TOO_LARGE",
            failureCode(epub(navXml = nav(1, extra = "<p>${"x".repeat(200)}</p>")), EpubLimits(maxNavigationBytes = 50)),
        )
    }
}
