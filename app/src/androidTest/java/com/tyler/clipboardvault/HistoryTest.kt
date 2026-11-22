package com.tyler.clipboardvault

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasErrorText
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class HistoryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before fun setup() {
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        ClipStore.init(context)
        ClipStore.all().forEach { ClipStore.delete(it.id) }
    }

    @Test fun editAndCopyPreservesWhitespacePinAndIdentity() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val original = seedClipboard(screen)
            ClipStore.togglePin(original.id)
            onView(withId(R.id.editButton)).perform(click())
            val revised = "  revised\nsecond line  "
            onView(withId(R.id.editor)).perform(replaceText(revised), closeSoftKeyboard())
            screen.recreate()
            onView(withId(R.id.editor)).check(matches(withText(revised)))
            onView(withText(R.string.save_and_copy)).perform(click())
            screen.onActivity {
                assertEquals(revised, it.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
                assertEquals(listOf(original.copy(text = revised, pinned = true)), ClipStore.all())
                assertTrue(File(it.filesDir, "clips.json").readText().contains("revised"))
            }
        }
    }

    @Test fun savingWithoutCopyDoesNotResurrectTheOriginalOnFocus() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val original = seedClipboard(screen)
            onView(withId(R.id.editButton)).perform(click())
            onView(withId(R.id.editor)).perform(replaceText("   "), closeSoftKeyboard())
            onView(withText(R.string.save)).perform(click())
            onView(withId(R.id.editor)).check(matches(hasErrorText(context.getString(R.string.clip_blank))))
            onView(withId(R.id.editor)).perform(replaceText("updated"), closeSoftKeyboard())
            onView(withText(R.string.save)).perform(click())
            screen.onActivity {
                assertEquals(original.text, it.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
                assertEquals(ClipboardWatcher.Result.UNCHANGED, ClipboardWatcher.capture(it))
                assertEquals(listOf(original.copy(text = "updated")), ClipStore.all())
                ClipStore.add("another clip")
                assertEquals(ClipStore.EditResult.DUPLICATE, ClipStore.editText(original.id, "another clip"))
                assertEquals("updated", ClipStore.find(original.id)?.text)
            }
        }
    }

    @Test fun flaggedSensitiveTextDoesNotEnterHistory() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            onView(withId(R.id.searchInput)).check(matches(isDisplayed()))
            screen.onActivity {
                val clip = ClipData.newPlainText("private", "sensitive test value")
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
                it.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                assertEquals(ClipboardWatcher.Result.SENSITIVE, ClipboardWatcher.capture(it))
                assertFalse(ClipStore.all().any { item -> item.text == "sensitive test value" })
            }
        }
    }

    @Test fun deletingCurrentClipKeepsItGoneUntilCopiedAgain() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val original = seedClipboard(screen)
            screen.onActivity {
                ClipStore.delete(original.id)
                assertEquals(ClipboardWatcher.Result.UNCHANGED, ClipboardWatcher.capture(it))
                assertTrue(ClipStore.all().isEmpty())
                it.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("new copy", original.text))
                assertEquals(ClipboardWatcher.Result.SAVED, ClipboardWatcher.capture(it))
                assertEquals(original.text, ClipStore.all().single().text)
            }
        }
    }

    @Test fun widgetCopiesStoredImageWithItsOriginalType() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            onView(withId(R.id.searchInput)).check(matches(isDisplayed()))
            screen.onActivity {
                val dir = File(it.filesDir, "images").apply { mkdirs() }
                val image = File.createTempFile("widget", ".img", dir)
                image.outputStream().use { stream ->
                    Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
                val source = androidx.core.content.FileProvider.getUriForFile(it, "${it.packageName}.fileprovider", image)
                assertTrue(ClipStore.addImage(source))
                val id = ClipStore.all().single { item -> item.isImage }.id
                val intent = Intent(ClipWidgetProvider.ACTION_COPY).putExtra(ClipWidgetProvider.EXTRA_ID, id)
                ClipWidgetProvider().onReceive(it, intent)
                val clip = it.getSystemService(ClipboardManager::class.java).primaryClip!!
                assertTrue(clip.description.hasMimeType("image/png"))
                val uri = clip.getItemAt(0).uri
                assertArrayEquals(image.readBytes(), it.contentResolver.openInputStream(uri)!!.use { stream -> stream.readBytes() })
                image.delete()
            }
        }
    }

    @Test fun saveHelpExplainsTheDeviceCaptureMode() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openActionBarOverflowOrOptionsMenu(context)
            onView(withText(R.string.save_options)).perform(click())
            val help = if (Build.VERSION.SDK_INT >= 29) R.string.save_help_restricted else R.string.save_help_legacy
            onView(withText(help)).check(matches(isDisplayed()))
        }
    }

    private fun seedClipboard(screen: ActivityScenario<MainActivity>): ClipItem {
        onView(withId(R.id.searchInput)).check(matches(isDisplayed()))
        screen.onActivity {
            // The test clicks immediately after seeding; don't keep outgoing rows
            // in the hierarchy for the pin/change crossfade.
            it.findViewById<RecyclerView>(R.id.recycler).itemAnimator = null
            // A previously focused activity may already have captured the emulator's clipboard.
            ClipStore.all().forEach { item -> ClipStore.delete(item.id) }
            val cm = it.getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("sample", "  original\ntext  "))
            ClipboardWatcher.capture(it)
        }
        return ClipStore.all().single().also { assertEquals("  original\ntext  ", it.text) }
    }
}
