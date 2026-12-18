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

import android.content.ClipData
import android.net.Uri
import android.os.BadParcelableException
import android.os.PersistableBundle
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class ClipboardContentTest {
    @Test
    fun givenMalformedDescription_whenReadingPreview_thenOnlyThatClipIsRejected() {
        val valid = ClipData.newPlainText("sample", "demo")
        val malformed = object : ClipData(valid) {
            override fun getDescription(): android.content.ClipDescription = throw BadParcelableException("invalid metadata")
        }
        assertNull(plainText(malformed))
        assertEquals("demo", plainText(valid))
    }

    @Test
    fun givenPlainText_whenMarkedSensitiveOrMixedWithUri_thenDoNotOfferIt() {
        val clip = ClipData.newPlainText("sample", "demo")
        assertEquals("demo", plainText(clip))
        val key = "android.content.extra.IS_SENSITIVE"
        clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
        assertNull(plainText(clip))
        clip.description.extras = PersistableBundle().apply { putBoolean(key, false) }
        assertEquals("demo", plainText(clip))
        clip.addItem(ClipData.Item(Uri.parse("content://example/sample")))
        assertNull(plainText(clip))
        assertNull(plainText(ClipData.newHtmlText("sample", "demo", "<b>demo</b>")))
    }
}
