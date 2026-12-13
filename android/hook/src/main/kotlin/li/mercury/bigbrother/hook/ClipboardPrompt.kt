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

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import li.mercury.bigbrother.hook.ClipboardConsent.Request

/** Own the window exclusively on a separate looper. A blocked reader may be its app's UI thread. */
internal class ClipboardPrompt(private val gate: ClipboardConsent, private val module: String, private val failed: () -> Unit) {
    private val handler by lazy {
        val thread = HandlerThread("BigBrother clipboard")
        thread.start()
        Handler(thread.looper)
    }
    private var consecutiveErrors = 0
    private var owner: Request? = null
    private var dialog: Dialog? = null
    private var unregister: (() -> Unit)? = null

    @SuppressLint("NewApi")
    private fun listen(r: Request, ui: Context) {
        // A broadcast already queued for a closed window must not affect its replacement.
        val leave = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (owner === r) {
                    gate.cancel(r)
                    close(r)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        ui.registerReceiver(leave, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
        unregister = { ui.unregisterReceiver(leave) }
    }

    fun open(r: Request, ui: Context, recipient: String, preview: String, foreground: () -> Boolean) {
        if (!handler.postAtTime({
                protect(r) {
                    if (gate.live(r) && foreground()) show(r, ui, recipient, preview, foreground) else gate.cancel(r)
                }
            }, r, SystemClock.uptimeMillis())
        ) {
            gate.cancel(r)
            failed()
        }
    }

    fun dismiss(r: Request) {
        try {
            handler.removeCallbacksAndMessages(r)
            if (!handler.post { close(r) }) failed()
        } catch (_: Throwable) {
            failed()
        }
    }

    private inline fun protect(r: Request, block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            gate.cancel(r)
            close(r)
            // A transient display/configuration failure only cancels this request.
            if (++consecutiveErrors >= 3) failed()
        }
    }

    @SuppressLint("NewApi", "MissingPermission")
    private fun show(r: Request, ui: Context, recipient: String, preview: String, foreground: () -> Boolean) {
        val strings = ui.createPackageContext(module, 0)
        val question = Dialog(ui, android.R.style.Theme_Material_Light_Dialog_Alert)
        question.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = ClipboardPanel(question.context, ClipboardLabels(strings, recipient), preview, r.policy.key != null) { allow, duration ->
            protect(r) {
                if (owner === r && gate.live(r) && foreground()) {
                    gate.answer(r, allow, duration)
                } else {
                    gate.cancel(r)
                }
                close(r)
            }
        }
        question.setContentView(panel.view)
        if (!gate.live(r)) return
        owner?.let(::close)
        owner = r
        dialog = question
        question.setOnCancelListener { gate.cancel(r) }
        question.setOnDismissListener {
            if (owner === r) {
                gate.cancel(r)
                close(r)
            }
        }
        question.setCanceledOnTouchOutside(false)
        checkNotNull(question.window).apply {
            setType(WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG)
            // An app waiting on its main thread cannot acknowledge a focus-loss event.
            // Cover the display so touches still never fall through to the waiting reader.
            addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setDimAmount(0.48f)
            setHideOverlayWindows(true)
            setTitle("BigBrother clipboard")
        }
        listen(r, ui)
        if (!gate.live(r)) return close(r)
        question.show()
        if (!gate.shown(r)) return close(r)
        consecutiveErrors = 0
        countdown(r, strings, panel.timer, foreground)
    }

    private fun countdown(r: Request, strings: Context, timer: TextView, foreground: () -> Boolean) {
        if (owner !== r) return
        val remaining = gate.remaining(r)
        if (remaining <= 0L || !gate.live(r) || !foreground()) {
            gate.cancel(r)
            return close(r)
        }
        val label = strings.getString(R.string.clipboard_countdown, (remaining + 999L) / 1000L)
        if (timer.text != label) timer.text = label
        handler.postDelayed({ protect(r) { countdown(r, strings, timer, foreground) } }, r, minOf(250L, remaining))
    }

    private fun close(r: Request) {
        if (owner !== r) return
        owner = null
        val stop = unregister
        unregister = null
        val previous = dialog
        dialog = null
        runCatching { handler.removeCallbacksAndMessages(r) }.onFailure { failed() }
        // The system may have already removed the receiver or detached the window.
        runCatching { stop?.invoke() }.onFailure { gate.cancel(r) }
        runCatching { previous?.dismiss() }.onFailure { gate.cancel(r) }
    }
}
