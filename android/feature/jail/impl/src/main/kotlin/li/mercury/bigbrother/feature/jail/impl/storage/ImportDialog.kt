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

package li.mercury.bigbrother.feature.jail.impl.storage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import li.mercury.bigbrother.core.model.ImportResult
import li.mercury.bigbrother.feature.jail.impl.R
import li.mercury.bigbrother.feature.jail.impl.network.formatBytes

@Composable
internal fun ImportDialog(state: SandboxFilesUiState, actions: SandboxFilesActions) {
    val files = state.pending
    if (files.isEmpty() && !state.importing && state.completed.isEmpty()) return
    val names = remember(files) { files.map { if (it.accepts(it.name)) it.name else "" }.toMutableStateList() }
    val valid = validImportNames(files, names)
    val finished = !state.importing && files.isEmpty()
    AlertDialog(
        onDismissRequest = actions.onCancelImport,
        title = {
            Text(
                when {
                    state.importing -> stringResource(R.string.jail_import_busy)
                    finished -> stringResource(R.string.jail_import_outcome)
                    else -> stringResource(R.string.jail_import_to, state.name, state.packageName)
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (files.isNotEmpty()) Text(stringResource(R.string.jail_import_notice))
                files.forEachIndexed { index, doc ->
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = names[index],
                        onValueChange = { names[index] = it.take(256) },
                        singleLine = true,
                        isError = !doc.accepts(names[index]),
                        label = { Text(stringResource(R.string.jail_import_name)) },
                        supportingText = { doc.size?.let { Text(formatBytes(it)) } },
                    )
                }
                if (!valid) Text(stringResource(R.string.jail_import_invalid))
                state.completed.forEach { (name, result) ->
                    val status = when (result) {
                        ImportResult.COPIED -> R.string.jail_import_copied
                        ImportResult.EXISTS -> R.string.jail_import_exists
                        ImportResult.UNCERTAIN -> R.string.jail_import_uncertain
                    }
                    Text(name + " — " + stringResource(status))
                }
            }
        },
        confirmButton = {
            if (files.isNotEmpty()) {
                TextButton(onClick = { actions.onConfirmImport(names.toList()) }, enabled = valid && state.canImport && state.failure == null) {
                    Text(stringResource(R.string.jail_import_copy))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onCancelImport) {
                Text(stringResource(if (finished) R.string.jail_import_done else R.string.jail_import_cancel))
            }
        },
    )
}
