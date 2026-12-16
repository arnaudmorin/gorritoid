package fr.amorin.gorritoid.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.data.VoteLabel

@Composable
fun VoteDialog(labels: List<VoteLabel>, onDismiss: () -> Unit, onSubmit: (Map<String, Int>, String) -> Unit) {
    val chosen = remember { mutableStateMapOf<String, Int>().apply { labels.forEach { put(it.name, it.current) } } }
    var message by remember { mutableStateOf("") }
    val changes = labels.filter { chosen[it.name] != it.current }.associate { it.name to chosen.getValue(it.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vote") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (labels.isEmpty()) Text("You cannot vote on this change.", color = Palette.muted)
                labels.forEach { l ->
                    val now = chosen.getValue(l.name)
                    Text(
                        l.name + if (now != l.current) "  (was ${signed(l.current)})" else "",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = rowGap) {
                        l.values.forEach { v ->
                            FilterChip(
                                selected = v == now,
                                onClick = { chosen[l.name] = v },
                                label = { Text(signed(v)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    labelColor = voteColor(v),
                                    selectedContainerColor = voteColor(v).copy(alpha = 0.2f),
                                    selectedLabelColor = voteColor(v),
                                ),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    message, { message = it },
                    label = { Text("Message (optional)") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = changes.isNotEmpty() || message.isNotBlank(), onClick = {
                onSubmit(changes, message.trim())
                onDismiss()
            }) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
