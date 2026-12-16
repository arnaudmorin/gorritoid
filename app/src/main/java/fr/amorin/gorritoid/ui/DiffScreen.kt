package fr.amorin.gorritoid.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.data.ChangeInfo
import fr.amorin.gorritoid.data.DiffRow
import fr.amorin.gorritoid.data.LineKind
import fr.amorin.gorritoid.data.Thread
import fr.amorin.gorritoid.data.commentLocation
import fr.amorin.gorritoid.data.displayPath
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiffScreen(state: PatchSetState, onBack: () -> Unit) {
    val change = state.change
    var compose by remember { mutableStateOf<ComposeRequest?>(null) }
    val canWrite = change.client.authenticated
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun headerIndex(path: String): Int {
        var index = 0
        for (f in state.files) {
            if (f.path == path) return index
            index += 1 + sectionSize(f)
        }
        return 0
    }

    LaunchedEffect(state.files) {
        state.startPath?.let { listState.scrollToItem(headerIndex(it)) }
    }

    fun reply(t: Thread) {
        compose = ComposeRequest("Reply", subtitle = "${displayPath(t.path)} ${commentLocation(t.root)}", withResolve = true, resolved = !t.unresolved) { text, resolved ->
            change.reply(t, text, resolved)
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                Column {
                    Text("Patch set ${state.revision}", maxLines = 1)
                    Text("${state.files.count { it.path != "/COMMIT_MSG" }} files", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                BasePicker(state)
                FileJumper(state) { path -> scope.launch { listState.scrollToItem(headerIndex(path)) } }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.loading || change.posting) LinearProgressIndicator(Modifier.fillMaxWidth())
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val code = rememberCodeStyle(constraints.maxWidth - with(LocalDensity.current) { (LINE_PADDING * 2).roundToPx() })
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                state.files.forEach { f ->
                    fileSection(
                        f, change.change, canWrite, code,
                        onLine = { row ->
                            if (state.canComment(row)) compose = ComposeRequest("Comment", subtitle = "${displayPath(f.path)}: ${row.text.trim()}") { text, _ ->
                                state.commentInput(row, text)?.let { change.comment(f.path, it, state.revision) }
                            }
                        },
                        onReply = ::reply,
                        onDone = { t -> change.reply(t, "Done", true) },
                    )
                }
                item(key = "end") { Gap(48) }
            }
            }
        }
    }
    compose?.let { ComposeDialog(it) { compose = null } }
}

/** Items a file contributes after its header; keep in step with [fileSection]. */
private fun sectionSize(f: FileSection): Int = when {
    f.diff == null -> 1
    f.diff?.binary == true -> 1
    else -> f.rows.size
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.fileSection(
    f: FileSection,
    info: ChangeInfo?,
    canWrite: Boolean,
    code: CodeStyle,
    onLine: (DiffRow.Line) -> Unit,
    onReply: (Thread) -> Unit,
    onDone: (Thread) -> Unit,
) {
    stickyHeader(key = "h:${f.path}") { FileHeader(f) }
    val diff = f.diff
    when {
        diff == null -> item(key = "s:${f.path}") {
            if (f.error != null) ErrorText(f.error!!)
            else Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        diff.binary -> item(key = "s:${f.path}") { Text("Binary file", color = Palette.muted, modifier = Modifier.padding(16.dp)) }
        else -> {
            val rows = f.rows
            val plain = f.path == "/COMMIT_MSG" && rows.none { it is DiffRow.Line && it.kind == LineKind.REMOVED }
            rows.forEachIndexed { i, row ->
                item(key = "r:${f.path}:$i", contentType = row::class) {
                    when (row) {
                        is DiffRow.Line -> DiffLine(if (plain) row.copy(kind = LineKind.CONTEXT) else row, code, onClick = if (canWrite) ({ onLine(row) }) else null)
                        is DiffRow.Fold -> FoldRow(row) { f.expanded = f.expanded + row.id }
                        is DiffRow.Comments -> Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            row.threads.forEach { t ->
                                ThreadCard(t, info, canWrite, withContext = false, onReply = { onReply(t) }, onDone = { onDone(t) }, modifier = Modifier.padding(bottom = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileHeader(f: FileSection) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (f.info.status.isNotEmpty()) Text(
                f.info.status, style = Mono, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp),
                color = when (f.info.status) { "A" -> Palette.green; "D" -> Palette.red; else -> Palette.yellow },
            )
            Text(
                if (f.info.oldPath.isNotEmpty()) "${f.info.oldPath} → ${f.path}" else displayPath(f.path),
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (f.threadCount > 0) {
                Icon(Icons.AutoMirrored.Outlined.Comment, "comments", tint = Palette.muted, modifier = Modifier.size(14.dp))
                Text(" ${f.threadCount}  ", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
            }
            if (f.path != "/COMMIT_MSG" && !f.info.binary) {
                Text("+${f.info.linesInserted}", style = MaterialTheme.typography.labelSmall, color = Palette.green)
                Gap(4)
                Text("-${f.info.linesDeleted}", style = MaterialTheme.typography.labelSmall, color = Palette.red)
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun FileJumper(state: PatchSetState, onJump: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.FormatListBulleted, "Jump to file") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.files.forEach { f ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(displayPath(f.path).substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if ('/' in f.path.trimStart('/')) Text(f.path.substringBeforeLast('/'), style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    onClick = { open = false; onJump(f.path) },
                )
            }
        }
    }
}

@Composable
private fun BasePicker(state: PatchSetState) {
    var open by remember { mutableStateOf(false) }
    val rev = state.revision
    Box {
        TextButton(onClick = { open = true }, enabled = rev > 1) {
            Text(if (state.base == 0) "vs base" else "vs PS${state.base}")
            if (rev > 1) Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Base (parent)") }, onClick = { open = false; state.selectBase(0) })
            for (b in rev - 1 downTo 1) {
                DropdownMenuItem(text = { Text("Patch set $b") }, onClick = { open = false; state.selectBase(b) })
            }
        }
    }
}

/** Code columns that must fit without wrapping; the usual 80 plus a little slack. */
private const val COLUMNS = 82

/** "1234+ ": one line number, the change sign, a space. */
private const val GUTTER = 6

private val LINE_PADDING = 4.dp

/** Monospace style sized so [GUTTER] + [COLUMNS] characters fill the width, and the gutter's width for wrapped lines. */
data class CodeStyle(val text: TextStyle, val gutterIndent: TextUnit)

@Composable
private fun rememberCodeStyle(widthPx: Int): CodeStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(widthPx, density) {
        val probe = "0".repeat(100)
        val charPx = measurer.measure(probe, Mono, softWrap = false).size.width / probe.length.toFloat()
        val scale = (widthPx / (charPx * (GUTTER + COLUMNS))).coerceAtMost(1f)
        val size = Mono.fontSize * scale
        CodeStyle(
            text = Mono.copy(fontSize = size, lineHeight = size * 1.3f),
            gutterIndent = with(density) { (charPx * scale * GUTTER).toSp() },
        )
    }
}

/**
 * One layout per line: a muted gutter with the new line number (the old one
 * for a removed line) and the sign, then the code, wrapped lines indented
 * past the gutter.
 */
@Composable
private fun DiffLine(line: DiffRow.Line, code: CodeStyle, onClick: (() -> Unit)?) {
    val bg = when (line.kind) {
        LineKind.ADDED -> Palette.addedBg
        LineKind.REMOVED -> Palette.removedBg
        LineKind.CONTEXT -> Color.Transparent
    }
    val muted = Palette.muted
    val text = remember(line, muted, code) {
        val (number, sign) = when (line.kind) {
            LineKind.ADDED -> line.b to '+'
            LineKind.REMOVED -> line.a to '-'
            LineKind.CONTEXT -> line.b to ' '
        }
        val gutter = number.toString().padStart(GUTTER - 2) + sign + " "
        buildAnnotatedString {
            withStyle(ParagraphStyle(textIndent = TextIndent(restLine = code.gutterIndent))) {
                withStyle(SpanStyle(color = muted)) { append(gutter) }
                append(line.text.replace("\t", "    "))
            }
        }
    }
    var m = Modifier.fillMaxWidth().background(bg)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Text(text, style = code.text, modifier = m.padding(horizontal = LINE_PADDING))
}

@Composable
private fun FoldRow(fold: DiffRow.Fold, onExpand: () -> Unit) {
    val expandable = fold.lines.isNotEmpty()
    Text(
        if (expandable) "⋯ ${fold.count} unchanged lines, tap to show" else "⋯ ${fold.count} unchanged lines",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .clickable(enabled = expandable, onClick = onExpand)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
