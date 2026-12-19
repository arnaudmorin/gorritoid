package fr.amorin.gorritoid.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.data.Filter
import fr.amorin.gorritoid.data.Settings
import fr.amorin.gorritoid.data.splitList

/** Filters are edited one per line as "Name = query". */
fun formatFilters(filters: List<Filter>) = filters.joinToString("\n") { "${it.name} = ${it.query}" }

fun parseFilters(text: String): List<Filter> = text.lines().mapNotNull { line ->
    val i = line.indexOf('=')
    if (i <= 0) return@mapNotNull null
    val name = line.substring(0, i).trim()
    val query = line.substring(i + 1).trim()
    if (name.isEmpty() || query.isEmpty()) null else Filter(name, query)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(current: Settings, canGoBack: Boolean, onBack: () -> Unit, onSave: (Settings, (String) -> Unit) -> Unit) {
    var url by rememberSaveable { mutableStateOf(current.url.ifEmpty { Settings.DEFAULT_URL }) }
    var username by rememberSaveable { mutableStateOf(current.username) }
    var token by rememberSaveable { mutableStateOf(current.token) }
    var filters by rememberSaveable { mutableStateOf(formatFilters(current.filters)) }
    var bots by rememberSaveable { mutableStateOf(current.bots.joinToString(", ")) }
    var hiddenVoters by rememberSaveable { mutableStateOf(current.hiddenVoters.joinToString(", ")) }
    var zuulUrl by rememberSaveable { mutableStateOf(current.zuulUrl) }
    var bugUrl by rememberSaveable { mutableStateOf(current.bugUrl) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Settings") },
            navigationIcon = {
                if (canGoBack) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            },
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            val field = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            OutlinedTextField(url, { url = it }, field, label = { Text("Gerrit URL") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(username, { username = it }, field, label = { Text("Username") }, singleLine = true)
            OutlinedTextField(token, { token = it }, field, label = { Text("HTTP token") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Text(
                "The token comes from Settings → HTTP Credentials on the Gerrit server. " +
                    "Leave username and token empty to browse public changes read-only.",
                style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(bottom = 16.dp),
            )
            OutlinedTextField(filters, { filters = it }, field, label = { Text("Tabs, one \"Name = query\" per line") }, minLines = 3)
            OutlinedTextField(bots, { bots = it }, field, label = { Text("Bot accounts, comma separated") }, singleLine = true)
            OutlinedTextField(
                hiddenVoters, { hiddenVoters = it }, field, singleLine = true,
                label = { Text("Hide votes from, comma separated") }, placeholder = { Text("Arista CI") },
            )
            OutlinedTextField(bugUrl, { bugUrl = it }, field, label = { Text("Bug URL, {id} is replaced") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(zuulUrl, { zuulUrl = it }, field, label = { Text("Zuul URL for live CI status, empty for none") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp)) }
            Button(
                enabled = !saving && url.isNotBlank(),
                onClick = {
                    saving = true
                    error = null
                    val s = Settings(
                        url = url.trim(), username = username.trim(), token = token.trim(),
                        bugUrl = bugUrl.trim().ifEmpty { Settings.DEFAULT_BUG_URL },
                        bots = splitList(bots), hiddenVoters = splitList(hiddenVoters), filters = parseFilters(filters),
                        zuulUrl = zuulUrl.trim(),
                    )
                    onSave(s) { saving = false; error = it }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Connect")
            }
        }
    }
}
