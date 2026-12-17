package com.facefusion.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.facefusion.mobile.PresetStore
import com.facefusion.mobile.R
import com.facefusion.mobile.Preset

/**
 * Saved option sets: name the current settings and keep them, or apply and delete earlier
 * ones. Rows rather than chips for the reason [SavedFacesDialog] gives -- this is where
 * things get deleted.
 */
@Composable
fun PresetsDialog(
    presets: List<Preset>,
    onSave: (String) -> Unit,
    onApply: (Preset) -> Unit,
    onDelete: (Preset) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val full = presets.size >= PresetStore.MAX &&
        presets.none { it.name.equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presets_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(PresetStore.MAX_NAME) },
                    label = { Text(stringResource(R.string.presets_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { onSave(name); name = "" },
                    enabled = name.isNotBlank() && !full,
                ) {
                    Text(stringResource(R.string.presets_save))
                }
                Spacer(Modifier.height(4.dp))
                if (presets.isEmpty()) {
                    Text(
                        stringResource(R.string.presets_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    presets.forEach { preset ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                preset.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton({ onApply(preset) }) {
                                Text(stringResource(R.string.presets_apply))
                            }
                            TextButton({ onDelete(preset) }) {
                                Text(stringResource(R.string.set_delete),
                                     color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.swap_close))
            }
        },
    )
}
