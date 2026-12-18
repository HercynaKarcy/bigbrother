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

package li.mercury.bigbrother.core.data.root

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DocumentStreamTest {
    @Test
    fun givenCompletedCopy_whenCancelledBeforeDispatch_thenKeepTheReply() = runTest {
        lateinit var worker: Runnable
        val executor = Executor { worker = it }
        val copied = 4L to CommandResult(true, 0, "copied 4", "")
        var delivered: Pair<Long, CommandResult>? = null
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            delivered = executor.awaitDocumentReply(onCancel = {}) { copied }
        }
        worker.run()
        assertEquals(null, delivered)
        request.cancel()
        request.join()
        assertEquals(copied, delivered)
    }

    @Test
    fun givenQueuedCopy_whenCancelledBeforeWorkerStarts_thenNeverOpenTheFile() = runTest {
        lateinit var worker: Runnable
        val executor = Executor { worker = it }
        var calls = 0
        var cancelled = 0
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            executor.awaitDocumentReply(onCancel = { cancelled++ }) {
                calls++
                error("unexpected transfer")
            }
        }
        request.cancel()
        worker.run()
        request.join()
        assertEquals(0, calls)
        assertEquals(1, cancelled)
    }

    @Test
    fun givenTwoChunks_whenCopied_thenOnlyOneFinalFrameIsSent() {
        val source = ByteArray(65537) { (it % 256).toByte() }
        val sink = ByteArrayOutputStream()
        var submissions = 0
        assertEquals(65537L, streamDocument(byteArrayOf(42), source.inputStream(), sink, { submissions++ }) { true })
        assertEquals(1, submissions)
        val wire = DataInputStream(sink.toByteArray().inputStream())
        assertEquals(1, wire.readInt())
        assertEquals(1, wire.readInt())
        assertEquals(42, wire.read())
        assertEquals(65536, wire.readInt())
        assertContentEquals(source.copyOf(65536), ByteArray(65536).also(wire::readFully))
        assertEquals(1, wire.readInt())
        assertEquals(0, wire.read())
        assertEquals(0, wire.readInt())
        assertEquals(-1, wire.read())
    }

    @Test
    fun givenCancellationAfterRead_whenStreaming_thenNeverSendsEndOfFile() {
        val sink = ByteArrayOutputStream()
        var submitted = false
        assertFailsWith<IllegalStateException> {
            streamDocument(byteArrayOf(1), byteArrayOf(5).inputStream(), sink, { submitted = true }) { sink.size() <= 9 }
        }
        assertFalse(submitted)
        assertEquals(14, sink.size())
    }
}
