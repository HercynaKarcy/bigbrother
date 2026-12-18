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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import li.mercury.bigbrother.core.data.RecordsException
import li.mercury.bigbrother.core.model.LoadFailure
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/** A zero frame marks normal EOF. A broken provider or cancelled transfer never sends it. */
internal fun streamDocument(header: ByteArray, source: InputStream, sink: OutputStream, submitting: () -> Unit, active: () -> Boolean): Long {
    require(header.size in 1..16384)
    val output = DataOutputStream(sink)
    output.writeInt(1)
    output.writeInt(header.size)
    output.write(header)
    val bytes = ByteArray(65536)
    var total = 0L
    while (active()) {
        val count = source.read(bytes)
        if (count < 0) {
            check(active())
            submitting()
            check(active())
            output.writeInt(0)
            output.flush()
            return total
        }
        check(count > 0)
        total += count
        check(total <= 2_147_483_648L)
        output.writeInt(count)
        output.write(bytes, 0, count)
    }
    error("transfer cancelled")
}

/**
 * The caller can cancel while the reply is queued on its dispatcher. Preserve a completed
 * publication before resuming. The caller records the result and checks cancellation before
 * starting another file. Keep the return path free of dispatcher switches.
 */
internal suspend fun Executor.awaitDocumentReply(
    onCancel: () -> Unit,
    transfer: (active: () -> Boolean) -> Pair<Long, CommandResult>,
): Pair<Long, CommandResult> {
    val completed = AtomicReference<Pair<Long, CommandResult>?>()
    try {
        return withTimeoutOrNull(120_000L) {
            suspendCancellableCoroutine<Pair<Long, CommandResult>> { continuation ->
                continuation.invokeOnCancellation { onCancel() }
                execute {
                    val result = runCatching {
                        check(continuation.isActive)
                        transfer { continuation.isActive }.also(completed::set)
                    }
                    continuation.resumeWith(result)
                }
            }
        } ?: completed.get() ?: throw RecordsException.CommandFailed(LoadFailure.Operation.TIMED_OUT)
    } catch (e: CancellationException) {
        return completed.get() ?: throw e
    }
}
