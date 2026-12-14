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

package li.mercury.bigbrother.core.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import li.mercury.bigbrother.core.common.dispatchers.BigBrotherDispatchers.IO
import li.mercury.bigbrother.core.common.dispatchers.Dispatcher
import li.mercury.bigbrother.core.data.RecordsException
import li.mercury.bigbrother.core.model.PickedDocument
import java.io.InputStream
import javax.inject.Inject

/** Only the unprivileged app opens picker URIs. No paths or persistent grants. */
internal class PickerDocuments @Inject constructor(
    @ApplicationContext context: Context,
    @Dispatcher(IO) private val io: CoroutineDispatcher,
) {
    private val resolver = context.contentResolver

    private fun uri(value: String): Uri = value.toUri().also {
        require(it.scheme == "content" && !it.authority.isNullOrEmpty() && it.userInfo == null)
    }

    suspend fun inspect(value: String): PickedDocument = withContext(io) {
        try {
            val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            resolver.query(uri(value), columns, null, null, null)?.use { cursor ->
                check(cursor.moveToFirst())
                val name = cursor.getColumnIndex(columns.first())
                val size = cursor.getColumnIndex(columns.last())
                PickedDocument(
                    value,
                    if (name >= 0) cursor.getString(name).orEmpty().take(256) else "",
                    if (size >= 0 && !cursor.isNull(size)) cursor.getLong(size).takeIf { it >= 0 } else null,
                )
            } ?: throw RecordsException.CommandFailed()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw RecordsException.CommandFailed()
        }
    }

    fun open(document: PickedDocument): InputStream = checkNotNull(resolver.openInputStream(uri(document.uri)))
}
