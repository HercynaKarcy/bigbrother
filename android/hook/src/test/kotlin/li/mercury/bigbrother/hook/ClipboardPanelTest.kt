/*
 * Copyright (C) 2026 Mercury Li
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package li.mercury.bigbrother.hook

import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import android.widget.TextView
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en")
class ClipboardPanelTest {
    private val copy = ClipboardLabels("com.example.reader", "Plain text", "Allow", "Deny") { it.name }
    private val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), android.R.style.Theme_Material_Light_Dialog_Alert)

    @Test
    fun givenShortText_whenPanelOpens_thenShowTheExactTextBeforeAnyInteractionAndDefaultToOnce() {
        val preview = "First line\n第二行 100%\twith spaces"
        val answers = mutableListOf<Pair<Boolean, Remember>>()
        val view = ClipboardPanel(context, copy, preview, true) { allowed, choice ->
            answers.add(allowed to choice)
        }.view
        val labels = view.labels()
        assertEquals(View.VISIBLE, labels.single { it.text.toString() == preview }.visibility)
        val options = labels.filterIsInstance<RadioButton>()
        assertEquals(Remember.entries.size, options.size)
        assertEquals(copy.duration(Remember.ONCE), options.single { it.isChecked }.text)
        assertTrue(answers.isEmpty())
        labels.single { it.text == copy.allow }.performClick()
        assertEquals(listOf(true to Remember.ONCE), answers)
    }

    @Test
    fun givenAnyDuration_whenSelected_thenOnlyTheFinalButtonAnswers() {
        for (duration in Remember.entries) {
            val answers = mutableListOf<Pair<Boolean, Remember>>()
            val view = ClipboardPanel(context, copy, "demo", true) { allowed, choice ->
                answers.add(allowed to choice)
            }.view
            val labels = view.labels()
            val options = labels.filterIsInstance<RadioButton>()
            val answer = options.single { it.text == copy.duration(duration) }
            answer.performClick()
            assertTrue(answers.isEmpty())
            assertEquals(answer, options.single { it.isChecked })
            labels.single { it.text == copy.deny }.performClick()
            assertEquals(listOf(false to duration), answers)
        }
    }

    @Test
    fun givenRememberSelected_whenSystemTakesAnEdgeGesture_thenDismissWithoutRemembering() {
        val answers = mutableListOf<Pair<Boolean, Remember>>()
        val panel = ClipboardPanel(context, copy, "demo", true) { allowed, choice ->
            answers.add(allowed to choice)
        }.view
        panel.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
        panel.layout(0, 0, 720, 1440)
        panel.labels().single { it.text == copy.duration(Remember.ALWAYS) }.performClick()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) {
            val event = MotionEvent.obtain(0L, 1L, action, 1f, 720f, 0)
            panel.dispatchTouchEvent(event)
            event.recycle()
        }
        assertEquals(listOf(false to Remember.ONCE), answers)
    }

    private fun View.labels(): List<TextView> = when (this) {
        is TextView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).labels() }
        else -> emptyList()
    }
}
