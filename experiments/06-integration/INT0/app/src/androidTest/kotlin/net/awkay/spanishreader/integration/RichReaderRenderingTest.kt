package net.awkay.spanishreader.integration

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RichReaderRenderingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mixedStylesKeepGestureAndMarkerCoordinatesAcrossFonts() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "rich-geometry-test.db"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        app.deleteDatabase(name)
        try {
            UserRepository(app, UserDatabase(app, name)).use { repo ->
                val source = "Él ***comió*** *café después de cruzar el puente* mientras llovía. Otra oración."
                val parsed = (MarkdownImporter.importText(source) as ImportResult.Success).document
                val id = repo.importDocument(parsed, DocumentSourceKind.PASTE)
                val controller = ReaderController(id, repo, LlmCoordinator(app), scope)
                runBlocking { controller.load() }
                val document = requireNotNull(controller.readerDocument)
                val paragraph = document.paragraphs.single()
                val settings = mutableStateOf(ReaderSettings(fontSizeSp = 20f, serif = true))
                var layout: TextLayoutResult? = null
                val marks = listOf(
                    HighlightOccurrence(paragraph.blockId, 3, 8, "one", LearningIntensity.HIGH),
                    HighlightOccurrence(paragraph.blockId, 9, 41, "two", LearningIntensity.MID),
                    HighlightOccurrence(paragraph.blockId, 51, 57, "three", LearningIntensity.LOW),
                )
                compose.setContent {
                    Box(Modifier.width(210.dp).background(ReaderColors.paper).padding(5.dp)) {
                        ReaderParagraphText(
                            paragraph, document, controller, readerTextStyle(settings.value),
                            ReadingPreferences(mode = ReadingMode.LEARNING), marks, null,
                            onLayout = { _, value -> layout = value },
                            onPosition = { _, _ -> },
                            onForget = {},
                        )
                    }
                }
                val node = compose.onNodeWithTag("reader-paragraph-0")
                for (serif in listOf(true, false)) {
                    var before: TextLayoutResult? = null
                    compose.runOnIdle {
                        settings.value = ReaderSettings(fontSizeSp = if (serif) 20f else 28f, serif = serif)
                        controller.dismissSelection()
                    }
                    val touch = compose.runOnIdle {
                        val value = requireNotNull(layout)
                        before = value
                        assertEquals(paragraph.text, value.layoutInput.text.text)
                        assertTrue(value.getLineForOffset(9) < value.getLineForOffset(40))
                        value.getBoundingBox(5).center
                    }
                    node.performTouchInput { click(touch) }
                    compose.runOnIdle {
                        assertEquals("comió", controller.selection?.text)
                        assertEquals(before!!.getBoundingBox(5), requireNotNull(layout).getBoundingBox(5))
                    }
                    val bitmap = node.captureToImage().asAndroidBitmap()
                    app.openFileOutput("rich-marker-${if (serif) "serif" else "sans"}.png", Context.MODE_PRIVATE).use {
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
            }
        } finally {
            scope.cancel()
            app.deleteDatabase(name)
        }
    }
}
