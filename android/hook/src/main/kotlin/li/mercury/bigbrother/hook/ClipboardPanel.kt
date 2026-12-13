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

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView

/** A single touch surface. Even a transient dropdown would take focus from the waiting reader. */
internal class ClipboardPanel(
    private val context: Context,
    private val labels: ClipboardLabels,
    preview: String,
    canRemember: Boolean,
    private val decide: (Boolean, Remember) -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density + 0.5f).toInt()
    private val buttons = mutableMapOf<Remember, RadioButton>()
    private var duration = Remember.ONCE

    val timer = label("", 14f).apply {
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(0xff805213.toInt())
    }

    private val content = column().apply {
        addView(
            label(labels.title, 18f).apply {
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, dp(14))
            },
        )
        addView(
            label(preview, 17f).apply {
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                background = rounded(0xffeef1f5.toInt(), 12)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                isSaveEnabled = false
            },
            MATCH_PARENT,
            WRAP_CONTENT,
        )
        if (canRemember) {
            addView(
                label(labels.notice, 13f).apply {
                    setPadding(0, dp(14), 0, dp(4))
                    setTextColor(0xff475569.toInt())
                },
            )
            addView(durations(Remember.ONCE, Remember.ALWAYS))
            addView(durations(Remember.ONE, Remember.FIVE, Remember.TEN))
            addView(durations(Remember.THIRTY, Remember.HOUR))
        }
    }

    private val card = column().apply {
        setPadding(dp(20), dp(20), dp(20), dp(10))
        background = rounded(Color.WHITE, 24)
        isClickable = true
        addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        addView(timer, MATCH_PARENT, dp(32))
        addView(
            LinearLayout(context).apply {
                gravity = Gravity.END
                addView(action(labels.deny, false), weight())
                addView(action(labels.allow, true), weight())
            },
        )
    }

    val view: FrameLayout = object : FrameLayout(context) {
        private var edge = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            // Predictive Back takes the touch stream away from this non-focusable window.
            // Only a gesture starting in the outer margin can dismiss the question.
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                edge = event.x < paddingLeft || event.x >= width - paddingRight
            }
            val handled = super.dispatchTouchEvent(event)
            if (edge && event.actionMasked == MotionEvent.ACTION_CANCEL) {
                edge = false
                decide(false, Remember.ONCE)
            }
            return handled
        }
    }.apply {
        filterTouchesWhenObscured = true
        isClickable = true
        setPadding(dp(16), dp(16), dp(16), dp(16))
        addView(card, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels - dp(32), dp(440)), WRAP_CONTENT, Gravity.CENTER))
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun weight() = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun label(value: String, size: Float) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(0xff172033.toInt())
    }

    private fun durations(vararg choices: Remember) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        for (choice in choices) {
            val option = RadioButton(context).apply {
                filterTouchesWhenObscured = true
                isSaveEnabled = false
                isChecked = choice == duration
                minHeight = dp(48)
                textSize = 14f
                text = labels.duration(choice)
                setOnClickListener {
                    duration = choice
                    buttons.forEach { (key, radio) -> radio.isChecked = key == choice }
                }
            }
            buttons[choice] = option
            addView(option, weight())
        }
    }

    private fun action(label: String, allow: Boolean) = Button(context, null, android.R.attr.buttonBarButtonStyle).apply {
        text = label
        isAllCaps = false
        minHeight = dp(48)
        filterTouchesWhenObscured = true
        if (allow) {
            background = rounded(0xff245cbb.toInt(), 24)
            setTextColor(Color.WHITE)
        }
        setOnClickListener { decide(allow, duration) }
    }
}

/** Resolve strings in the module context while the system supplies the window theme. */
internal class ClipboardLabels(
    val title: String,
    val notice: String,
    val allow: String,
    val deny: String,
    val duration: (Remember) -> String,
) {
    constructor(strings: Context, recipient: String) : this(
        strings.getString(R.string.clipboard_request, recipient),
        strings.getString(R.string.clipboard_notice),
        strings.getString(R.string.clipboard_allow),
        strings.getString(R.string.clipboard_deny),
        { choice ->
            when (choice) {
                Remember.ONCE -> strings.getString(R.string.clipboard_once)
                Remember.ALWAYS -> strings.getString(R.string.clipboard_always)
                else -> strings.getString(R.string.clipboard_minutes, choice.minutes)
            }
        },
    )
}
