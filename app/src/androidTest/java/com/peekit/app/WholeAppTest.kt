package com.peekit.app

import android.Manifest
import android.os.Build
import android.util.Log
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * Uses the real app like a person would, on a phone with real files (see .github/scripts/phone-test.sh):
 * 270 pictures and 56 videos, so 20 pictures and 6 videos are outside "the latest".
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class WholeAppTest {

    private val permissions = when {
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    // The older rule runs screen code on background threads, which the real app never does, and then fails at random.
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(*permissions))
        .around(compose)

    @Test
    fun fromFirstOpenToYearInPhotos() {
        // First open
        waitForText("Choose folders")
        screen("welcome")
        tap("Choose folders")
        waitForText("Latest 250 photos and 50 videos")
        waitForText("Everything, 326 files")
        waitForText("Takes longer: ", substring = true)
        screen("folders")
        compose.onNode(hasText("Start with", substring = true)).performClick()

        // Typing: every letter arrives and the box keeps the keyboard
        waitForTag("search-box")
        screen("search home")
        compose.onNodeWithTag("search-box").performClick()
        for (letter in "pasta") {
            compose.onNodeWithTag("search-box").performTextInput(letter.toString())
            compose.onNodeWithTag("search-box").assertIsFocused()
        }
        compose.onNodeWithTag("search-box").assertTextEquals("pasta")
        screen("typing")
        compose.onNodeWithTag("search-box").performTextClearance()
        closeKeyboard()

        // Only the latest are read, and the rest has a time
        tap("Library", substring = true)
        waitForText("Your latest 250 photos and 50 videos")
        waitForText("There are 20 photos and 6 videos more on this phone", substring = true)
        screen("library working")

        // Pause really pauses, and nothing stays stuck
        waitForText("Pause")
        tap("Pause")
        waitForText("Process now")
        Thread.sleep(3_000)
        waitForText("Process now")
        tap("Process now")
        waitForText("Pause")

        val started = System.currentTimeMillis()
        waitForText("All 300 are ready", minutes = 25)
        say("300 files read in ${(System.currentTimeMillis() - started) / 1000} s")
        screen("library ready")

        // Words on a picture, words on a video, and spoken words
        tap("Search")
        search("invoice")
        screen("results")
        search("volcano")
        search("country")
        compose.onNodeWithTag("search-list").performScrollToNode(hasText("jfk", substring = true))
        compose.onAllNodesWithText("jfk", substring = true).onFirst().performClick()
        waitForText("Share clip")
        Thread.sleep(2_500)
        screen("player")
        back()
        waitForTag("search-box")
        // Going back keeps the results
        waitForText("jfk", substring = true)

        // Everything
        compose.onNodeWithTag("search-box").performTextClearance()
        closeKeyboard()
        tap("Library")
        waitForTag("library")
        compose.onNodeWithTag("library").performScrollToNode(hasTestTag("scope-card"))
        tap("Add everything")
        waitForText("Add everything?")
        waitForText("At the speed of this phone, that takes", substring = true)
        screen("add everything")
        compose.onAllNodesWithText("Add everything")[compose.onAllNodesWithText("Add everything").fetchSemanticsNodes().lastIndex].performClick()
        waitForText("All 326 are ready", minutes = 10)
        waitForText("Reading everything")
        screen("everything ready")

        // Your year
        compose.onNodeWithTag("library").performScrollToNode(hasTestTag("year-card"))
        compose.onNodeWithTag("year-card").performClick()
        waitForTag("year")
        // The Android 11 test phone has a WebView from 2020. Real phones update it through the Play Store.
        val tooOld = runCatching { compose.waitUntil(20_000) { exists("One update needed") } }.isSuccess
        if (tooOld) {
            screen("year needs an update")
            tap("Go back")
        } else {
            yearPage()
        }

        // Settings, then back and forth quickly
        waitForTag("library")
        tap("Settings")
        waitForText("Peekit is free")
        screen("settings")
        repeat(6) {
            tap("Library")
            tap("Settings")
            tap("Search")
        }
        waitForTag("search-box")
        assertTrue("no paywall words left", listOf("Unlock", "Restore purchase", "free plan").none { exists(it) })

        // Turn the phone while something is typed
        compose.onNodeWithTag("search-box").performTextClearance()
        compose.onNodeWithTag("search-box").performTextInput("invoice")
        waitForText("1 match in 1 file")
        compose.activityRule.scenario.recreate()
        waitForText("1 match in 1 file")
    }

    /** The year is a web page inside the app, so it is checked with its own test hook. */
    private fun yearPage() {
        fun js(code: String): String {
            var answer: String? = null
            compose.activity.runOnUiThread {
                val web = findWebView(compose.activity.window.decorView)
                if (web == null) answer = "no page" else web.evaluateJavascript(code) { answer = it }
            }
            val until = System.currentTimeMillis() + 10_000
            while (answer == null && System.currentTimeMillis() < until) Thread.sleep(50)
            return answer ?: "no answer"
        }
        val first = js("document.querySelector('#gate').hidden+' '+document.querySelector('#yrs').textContent+' '+document.querySelector('#mon').textContent")
        say("year choices: $first")
        assertTrue(first, first.startsWith("\"false"))
        val size = js("innerWidth+' '+innerHeight+' '+document.querySelector('#ph').clientHeight")
        say("year page size: $size")
        assertTrue("The page has no height: $size", size.trim('"').split(' ').all { (it.toIntOrNull() ?: 0) > 300 })
        js("document.querySelector('#go').click()")
        Thread.sleep(16_000)
        seePictures()
        val story = js("(()=>{const t=__t();return JSON.stringify({at:t.at,n:t.S.n,deck:t.deck.join(' '),tiles:t.n,shots:t.S.shots&&t.S.shots.length,videos:t.S.vids&&t.S.vids.length,colour:t.S.color,title:document.querySelector('#tx h1').textContent})})()")
        say("year story: $story")
        assertTrue(story, story.contains("\\\"n\\\":326"))
        assertTrue("The year must move on by itself: $story", !story.contains("\\\"at\\\":0"))
        assertTrue(story, story.contains("colour"))
        js("document.querySelector('#pause').click()")
        repeat(9) {
            js("document.querySelector('#next').click()")
            Thread.sleep(1_200)
        }
        val last = js("document.querySelector('#tx h1').textContent+' '+document.querySelectorAll('#card img').length")
        say("year end: $last")
        assertTrue(last, last.contains("That was your year 1"))
        js("[...document.querySelectorAll('#act button')].find(b=>b.textContent=='Save picture').click()")
        Thread.sleep(3_000)
        val saved = js("document.querySelector('#msg').textContent")
        say("year save: $saved")
        assertTrue(saved, saved.contains("Saved to your gallery"))
        js("document.querySelector('#x').click()")
    }

    /** Looks at the real screen: the first card must show many colours, not one empty blue page. */
    private fun seePictures() {
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            .copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val colours = HashSet<Int>()
        for (x in 0 until shot.width step 12) for (y in shot.height / 4 until shot.height * 3 / 4 step 12) {
            colours += shot.getPixel(x, y) and 0xF0F0F0
        }
        say("colours seen on the first year card: ${colours.size}")
        assertTrue("The year looks empty: ${colours.size} colours", colours.size > 20)
    }

    private fun findWebView(view: android.view.View): android.webkit.WebView? {
        if (view is android.webkit.WebView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findWebView(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun search(word: String) {
        waitForTag("search-box")
        compose.onNodeWithTag("search-box").performTextClearance()
        compose.onNodeWithTag("search-box").performTextInput(word)
        compose.waitUntil(15_000) { exists("in 1 file", true) || exists(" files", true) }
        closeKeyboard()
        say("searched $word")
        assertTrue("$word was not found", !exists("Nothing found"))
    }

    private fun exists(text: String, substring: Boolean = false) =
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes(false).isNotEmpty()

    private fun waitForText(text: String, substring: Boolean = false, minutes: Int = 0) {
        val until = if (minutes == 0) 30_000L else minutes * 60_000L
        try {
            compose.waitUntil(until) { exists(text, substring) }
        } catch (e: Throwable) {
            screen("while waiting for \"$text\"")
            throw AssertionError("Never saw \"$text\"", e)
        }
    }

    private fun waitForTag(tag: String) = compose.waitUntil(30_000) {
        compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes(false).isNotEmpty()
    }

    private fun tap(text: String, substring: Boolean = false) {
        waitForText(text, substring)
        compose.onAllNodesWithText(text, substring = substring).onFirst().performClick()
    }

    private fun back() = compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun closeKeyboard() {
        Thread.sleep(500) // It may still be opening.
        val window = compose.activity.window
        compose.activity.runOnUiThread {
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        Thread.sleep(800)
    }

    private fun say(text: String) {
        Log.i("PeekitTest", text)
    }

    /** Saves a picture, and writes every text on the screen with its place, in dp. */
    private fun screen(name: String) {
        Thread.sleep(700)
        runCatching {
            val folder = File(compose.activity.getExternalFilesDir(null), "screens").apply { mkdirs() }
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { shot ->
                File(folder, name.replace(Regex("[^a-z0-9]+"), "-") + ".png").outputStream()
                    .use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        val density = compose.activity.resources.displayMetrics.density
        fun show(node: SemanticsNode, out: StringBuilder) {
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")
                ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { "[$it]" }
            if (text != null) {
                val b = node.boundsInRoot
                out.append("\n  ${(b.left / density).toInt()},${(b.top / density).toInt()} to ${(b.right / density).toInt()},${(b.bottom / density).toInt()}  ${text.take(90).replace('\n', '/')}")
            }
            node.children.forEach { show(it, out) }
        }
        val out = StringBuilder("SCREEN $name")
        runCatching { compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().forEach { show(it, out) } }
        out.toString().chunked(3_500).forEach(::say)
    }
}
