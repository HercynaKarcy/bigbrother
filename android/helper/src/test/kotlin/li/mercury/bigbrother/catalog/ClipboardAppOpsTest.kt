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

package li.mercury.bigbrother.catalog

import li.mercury.bigbrother.catalog.AppOpsGuardProtocol.MODE_ALLOWED
import li.mercury.bigbrother.catalog.AppOpsGuardProtocol.MODE_IGNORED
import li.mercury.bigbrother.catalog.FakeAndroid.Companion.ACCOUNTS_OP_NAME
import li.mercury.bigbrother.catalog.FakeAndroid.Companion.CLIPBOARD_OP_NAME
import org.junit.Test
import kotlin.test.assertEquals

class ClipboardAppOpsTest {
    @Test
    fun givenBlockedClipboardAndAccounts_whenAsking_thenOnlyRestoreClipboardOnce() {
        val android = FakeAndroid()
        val daemon = DaemonDouble(android)
        daemon.set("accounts", "on")
        daemon.set("clipboard", "on")
        daemon.enable()
        daemon.check()
        assertEquals(MODE_IGNORED, android.mode(CLIPBOARD_OP_NAME))
        daemon.set("clipboard", "ask")
        repeat(3) { daemon.check() }
        assertEquals(MODE_ALLOWED, android.mode(CLIPBOARD_OP_NAME))
        assertEquals(2, android.helperWrites[CLIPBOARD_OP_NAME])
        assertEquals(MODE_IGNORED, android.mode(ACCOUNTS_OP_NAME))
        assertEquals(1, android.helperWrites[ACCOUNTS_OP_NAME])
        daemon.disable()
        assertEquals(MODE_ALLOWED, android.mode(ACCOUNTS_OP_NAME))
        assertEquals(2, android.helperWrites[ACCOUNTS_OP_NAME])
    }

    @Test
    fun givenIndependentClipboardDenial_whenAsking_thenNeverOverrideIt() {
        val android = FakeAndroid()
        android.userSetsMode(CLIPBOARD_OP_NAME, MODE_IGNORED)
        val daemon = DaemonDouble(android)
        daemon.set("clipboard", "on")
        daemon.enable()
        daemon.set("clipboard", "ask")
        daemon.check()
        assertEquals(MODE_IGNORED, android.mode(CLIPBOARD_OP_NAME))
        assertEquals(0, android.helperWrites.getOrDefault(CLIPBOARD_OP_NAME, 0))
    }
}
