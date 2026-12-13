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
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import io.github.libxposed.api.XposedInterface.Chain
import java.lang.reflect.Method

internal class ClipboardPreview(val service: Any, val clip: ClipData, val text: String)

@SuppressLint("PrivateApi")
internal class ClipboardApi(private val loader: ClassLoader) {
    private val base = "com.android.server.clipboard.ClipboardService"
    private val service = loader.loadClass(base)
    private val impl = loader.loadClass("$base\$ClipboardImpl")
    private val slot = loader.loadClass("$base\$Clipboard")
    private val intType = Integer.TYPE
    private val outer = impl.declaredFields.single { it.type == service }.apply { isAccessible = true }
    private val lock = service.getDeclaredField("mLock").apply { isAccessible = true }
    private val data = slot.getDeclaredField("primaryClip").apply { isAccessible = true }
    private val find = service.getDeclaredMethod("getClipboardLocked", intType, intType).apply { isAccessible = true }
    private val device = service.getDeclaredMethod("getIntendingDeviceId", intType, intType).apply { isAccessible = true }
    private val thread = loader.loadClass("android.app.ActivityThread")
    private val current = thread.getMethod("currentActivityThread")
    private val context = thread.getMethod("getSystemUiContext")
    private val wm = loader.loadClass("com.android.server.wm.WindowManagerInternal")
    private val focus = wm.getMethod("isUidFocused", intType)
    private val local = loader.loadClass("com.android.server.LocalServices").getMethod("getService", Class::class.java)

    private val userId = slot.getDeclaredField("userId").apply { isAccessible = true }
    private val deviceId = slot.getDeclaredField("deviceId").apply { isAccessible = true }

    val read = reader("getPrimaryClip", ClipData::class.java)
    private val has = reader("hasPrimaryClip", java.lang.Boolean.TYPE)
    val probes = listOf(has, reader("hasClipboardText", java.lang.Boolean.TYPE), reader("getPrimaryClipDescription", ClipDescription::class.java))
    val write = service.getDeclaredMethod("setPrimaryClipInternalNoClassifyLocked", slot, ClipData::class.java, intType, String::class.java)
    val owner = service.getDeclaredMethod("addActiveOwnerLocked", intType, intType, String::class.java)

    init {
        check(userId.type == intType && deviceId.type == intType)
        check(find.returnType == slot && data.type == ClipData::class.java && device.returnType == intType)
        check(write.returnType == Void.TYPE && owner.returnType == Void.TYPE)
    }

    private fun reader(name: String, result: Class<*>): Method = impl.getDeclaredMethod(name, String::class.java, String::class.java, intType, intType).apply {
        check(returnType == result)
        isAccessible = true
    }

    // Back integrates with navigation only. Platform variations must not disable clipboard policy.
    fun backNavigation(): Method = loader.loadClass("com.android.server.wm.ActivityTaskManagerService").getDeclaredMethod(
        "startBackNavigation",
        loader.loadClass("android.os.RemoteCallback"),
        loader.loadClass("android.window.BackAnimationAdapter"),
    )

    fun backGesture(): Int = loader.loadClass("android.hardware.input.KeyGestureEvent").getField("KEY_GESTURE_TYPE_BACK").getInt(null)

    fun gestureCallback(): Method = loader.loadClass("com.android.server.policy.PhoneWindowManager")
        .getDeclaredMethod("notifyKeyGestureCompletedOnActionUp", android.view.KeyEvent::class.java, intType)
        .apply { check(returnType == Void.TYPE) }

    fun primary(clipboard: Any?): Boolean = userId.getInt(clipboard) == 0 && deviceId.getInt(clipboard) == 0

    fun ui(): Context = context.invoke(current.invoke(null)) as Context

    fun focused(uid: Int): Boolean = local.invoke(null, wm)?.let { focus.invoke(it, uid) } == true

    fun defaultDevice(chain: Chain, uid: Int): Boolean = device.invoke(outer.get(chain.thisObject), 0, uid) == 0

    fun present(chain: Chain): Boolean = has.invoke(chain.thisObject, chain.getArg(0), chain.getArg(1), 0, 0) == true

    fun preview(chain: Chain): ClipboardPreview? {
        val instance = checkNotNull(outer.get(chain.thisObject))
        val monitor = checkNotNull(lock.get(instance))
        if (Thread.holdsLock(monitor)) return null
        return synchronized(monitor) {
            val clip = currentClip(instance) ?: return null
            ClipboardPreview(instance, clip, plainText(clip) ?: return null)
        }
    }

    fun unchanged(chain: Chain, preview: ClipboardPreview): Boolean = chain.thisObject === preview.service &&
        Thread.holdsLock(checkNotNull(lock.get(preview.service))) && currentClip(preview.service) === preview.clip && plainText(preview.clip) == preview.text

    private fun currentClip(instance: Any): ClipData? = find.invoke(instance, 0, 0)?.let { data.get(it) as? ClipData }
}

internal fun plainText(clip: ClipData): String? = try {
    checkedPlainText(clip)
} catch (_: RuntimeException) {
    // Malformed provider metadata is an unsupported clip, not a hook failure.
    null
}

private fun checkedPlainText(clip: ClipData): String? {
    if (clip.itemCount != 1) return null
    val description = clip.description ?: return null
    if (description.mimeTypeCount != 1 || description.getMimeType(0) != ClipDescription.MIMETYPE_TEXT_PLAIN) return null
    // Refuse sensitive or unrecognized metadata, including malformed provider extras.
    val extras = description.extras
    if (extras != null && !extras.isEmpty && (extras.keySet() != setOf("android.content.extra.IS_SENSITIVE") || extras.getBoolean("android.content.extra.IS_SENSITIVE", true))) return null
    val item = clip.getItemAt(0)
    if (item.uri != null || item.intent != null || item.htmlText != null) return null
    return previewText(item.text)
}
