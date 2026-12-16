package fr.amorin.gorritoid.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.data.ChainPos
import fr.amorin.gorritoid.data.ChangeInfo
import fr.amorin.gorritoid.data.StatusFilter
import fr.amorin.gorritoid.data.age
import fr.amorin.gorritoid.data.labelAbbrev
import fr.amorin.gorritoid.data.myVotes

private val LIST_LABELS = listOf("Code-Review", "Verified", "Workflow")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangesScreen(state: ListState, selfId: Int, onOpen: (ChangeInfo) -> Unit, onSettings: () -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchText by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun submit() {
        keyboard?.hide()
        state.runSearch(searchText.text)
    }
    LaunchedEffect(searching) { if (searching) searchFocus.requestFocus() }

    Scaffold(topBar = {
        if (searching) {
            TopAppBar(
                title = {
                    TextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        singleLine = true,
                        placeholder = { Text("project:foo status:open …") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        searching = false
                        if (state.search != null) state.selectTab(state.tab)
                    }) { Icon(Icons.Default.Close, "Close search") }
                },
                actions = { IconButton(onClick = ::submit) { Icon(Icons.Default.Search, "Search") } },
            )
        } else {
            TopAppBar(
                title = { Text("Gorritoid") },
                actions = {
                    IconButton(onClick = {
                        searchText = TextFieldValue(state.query, TextRange(state.query.length))
                        searching = true
                    }) { Icon(Icons.Default.Search, "Search") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.search == null) {
                PrimaryScrollableTabRow(selectedTabIndex = state.tab, edgePadding = 8.dp) {
                    state.filters.forEachIndexed { i, f ->
                        Tab(selected = i == state.tab, onClick = { state.selectTab(i) }, text = { Text(f.name) })
                    }
                }
            }
            Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = rowGap) {
                StatusFilter.entries.forEach { s ->
                    FilterChip(selected = state.status == s, onClick = { state.selectStatus(s) }, label = { Text(s.label) })
                }
            }
            state.error?.let { ErrorText(it) }
            val listState = rememberLazyListState()
            val nearEnd by remember {
                derivedStateOf {
                    val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    last >= listState.layoutInfo.totalItemsCount - 5
                }
            }
            LaunchedEffect(nearEnd, state.changes.size) { if (nearEnd) state.loadMore() }
            LaunchedEffect(state.query, state.status) { listState.scrollToItem(0) }

            PullToRefreshBox(isRefreshing = state.loading && state.changes.isEmpty(), onRefresh = state::refresh, modifier = Modifier.fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    if (!state.loading && state.changes.isEmpty() && state.error == null) {
                        item { Centered { Text("No changes", color = Palette.muted) } }
                    }
                    val changes = state.changes
                    itemsIndexed(changes, key = { _, c -> c.id }) { i, c ->
                        val chain = state.chains[c.number]
                        ChangeRow(c, chain, chain?.let { state.chainSlots[it.base] }, selfId, canStar = state.client.authenticated, onStar = { state.toggleStar(c) }, onClick = { onOpen(c) })
                        val next = changes.getOrNull(i + 1)?.let { state.chains[it.number] }
                        if (chain == null || next?.base != chain.base) HorizontalDivider()
                    }
                    if (state.loading && state.changes.isNotEmpty()) {
                        item { Centered { CircularProgressIndicator() } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(c: ChangeInfo, chain: ChainPos?, slot: Int?, selfId: Int, canStar: Boolean, onStar: () -> Unit, onClick: () -> Unit) {
    val color = chain?.let { chainColor(slot ?: it.base) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(color ?: Color.Transparent))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)) {
            val subject = buildAnnotatedString {
                if (chain != null && color != null) {
                    withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(chain.tag) }
                    append("  ")
                }
                append(c.subject)
            }
            Text(subject, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${c.number} · ${c.project.substringAfterLast('/')} · ${c.owner.label} · ${age(c.updated)}",
                style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(c)
                LIST_LABELS.forEach { name -> if (c.labels.containsKey(name)) VoteCell(labelAbbrev(name), c.labels[name]) }
                val mine = myVotes(c, selfId, LIST_LABELS)
                if (mine.isNotEmpty()) {
                    Text("me " + mine.joinToString(" ") { (l, v) -> l + signed(v) }, style = MaterialTheme.typography.labelMedium, color = Palette.yellow)
                }
                if (c.unresolvedCommentCount > 0) {
                    Text("● ${c.unresolvedCommentCount}", style = MaterialTheme.typography.labelMedium, color = Palette.red)
                }
            }
        }
        if (canStar) {
            IconButton(onClick = onStar) {
                if (c.starred) Icon(Icons.Default.Star, "Unstar", tint = Palette.yellow)
                else Icon(Icons.Default.StarBorder, "Star", tint = Palette.muted)
            }
        }
    }
}
