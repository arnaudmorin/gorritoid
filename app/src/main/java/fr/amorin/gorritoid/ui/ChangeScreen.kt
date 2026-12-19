package fr.amorin.gorritoid.ui

import androidx.compose.ui.graphics.Color
import fr.amorin.gorritoid.data.LiveState
import fr.amorin.gorritoid.data.LiveJob
import fr.amorin.gorritoid.data.LiveRun
import androidx.compose.material3.AssistChip
import fr.amorin.gorritoid.data.latestCiReports
import fr.amorin.gorritoid.data.CiReport
import fr.amorin.gorritoid.data.CiJob
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import fr.amorin.gorritoid.data.withoutCommentCount
import fr.amorin.gorritoid.data.CommentInfo
import androidx.compose.foundation.layout.BoxWithConstraints
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.data.ChangeInfo
import fr.amorin.gorritoid.data.ChangeMessageInfo
import fr.amorin.gorritoid.data.Thread
import fr.amorin.gorritoid.data.ageText
import fr.amorin.gorritoid.data.bugUrl
import fr.amorin.gorritoid.data.commentLocation
import fr.amorin.gorritoid.data.displayPath
import fr.amorin.gorritoid.data.inRange
import fr.amorin.gorritoid.data.parseBugRefs
import fr.amorin.gorritoid.data.resolvePlaceholders
import fr.amorin.gorritoid.data.splitMessages
import fr.amorin.gorritoid.data.voteLabels
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeScreen(state: ChangeState, selfId: Int, onBack: () -> Unit, onFile: (String?) -> Unit, onOpenChange: (String, Int) -> Unit) {
    val context = LocalContext.current
    var compose by remember { mutableStateOf<ComposeRequest?>(null) }
    var voting by remember { mutableStateOf(false) }
    val c = state.change
    val canWrite = state.client.authenticated

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${state.number}") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (c != null && canWrite) IconButton(onClick = state::toggleStar) {
                        if (c.starred) Icon(Icons.Default.Star, "Unstar", tint = Palette.yellow) else Icon(Icons.Default.StarBorder, "Star")
                    }
                    IconButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.client.changeUrl(state.project, state.number))))
                    }) { Icon(Icons.Default.OpenInBrowser, "Open in browser") }
                    IconButton(onClick = state::load) { Icon(Icons.Default.Refresh, "Refresh") }
                },
            )
        },
        bottomBar = {
            if (c != null && canWrite) BottomAppBar {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = rowGap) {
                    OutlinedButton(onClick = {
                        compose = ComposeRequest("Message on change ${state.number}") { text, _ -> state.message(text) }
                    }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.Comment, null)
                        Gap()
                        Text("Message")
                    }
                    Button(onClick = { voting = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.HowToVote, null)
                        Gap()
                        Text("Vote")
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.loading || state.posting) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { ErrorText(it) }
            if (c == null) {
                if (state.loading) Centered { CircularProgressIndicator() }
                return@Column
            }
            ChangeBody(
                c, state, canWrite,
                isOwner = canWrite && selfId != 0 && c.owner.accountId == selfId,
                onFile = onFile,
                onOpenChange = onOpenChange,
                onReply = { t ->
                    compose = ComposeRequest("Reply", subtitle = "${displayPath(t.path)} ${commentLocation(t.root)}", withResolve = true, resolved = !t.unresolved) { text, resolved ->
                        state.reply(t, text, resolved)
                    }
                },
                onDone = { t -> state.reply(t, "Done", resolved = true) },
            )
        }
    }

    compose?.let { ComposeDialog(it) { compose = null } }
    if (voting && c != null) {
        VoteDialog(voteLabels(c, selfId), onDismiss = { voting = false }) { labels, message -> state.vote(labels, message) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeBody(c: ChangeInfo, state: ChangeState, canWrite: Boolean, isOwner: Boolean, onFile: (String?) -> Unit, onOpenChange: (String, Int) -> Unit, onReply: (Thread) -> Unit, onDone: (Thread) -> Unit) {
    val rev = c.currentRevisionInfo
    val (humans, bots) = remember(c) { splitMessages(c.messages, state.settings.bots) }
    val ciReports = remember(c) { latestCiReports(c.messages) }
    val pad = Modifier.padding(horizontal = 16.dp)

    LazyColumn(Modifier.fillMaxSize(), state = state.listState) {
        item {
            Column(pad.padding(top = 12.dp)) {
                Text(c.subject, style = MaterialTheme.typography.titleLarge)
                FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = rowGap, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusBadge(c)
                    if (c.isPrivate) Badge("private", Palette.red)
                    if (c.starred) Badge("★ starred", Palette.yellow)
                    if (isOwner && c.status == "NEW") {
                        AssistChip(
                            onClick = { state.setWorkInProgress(!c.workInProgress) },
                            enabled = !state.posting,
                            label = { Text(if (c.workInProgress) "Mark ready for review" else "Mark work in progress") },
                            modifier = Modifier.height(28.dp),
                        )
                    }
                }
                Meta("owner", c.owner.label)
                Meta("project", c.project)
                Meta("branch", c.branch)
                if (c.topic.isNotEmpty()) Meta("topic", c.topic)
                if (c.hashtags.isNotEmpty()) Meta("hashtags", c.hashtags.joinToString(", "))
                Meta("updated", ageText(c.updated))
                if (c.status == "MERGED" && c.submitter != null) Meta("submitted", "${c.submitter.label} ${ageText(c.submitted)}")
                rev?.commit?.let { commit ->
                    parseBugRefs(commit.message).forEach { ref ->
                        val url = bugUrl(state.settings.bugUrl, ref.id)
                        Row {
                            Text("${ref.kind.lowercase()} bug ".padEnd(14), style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.width(90.dp))
                            LinkText(url, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (c.labels.isNotEmpty()) {
            item { SectionTitle("Labels", pad) }
            items(c.labels.keys.sorted()) { name ->
                val votes = c.labels.getValue(name).all.filter { it.value != 0 }
                Row(pad.padding(vertical = 2.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(160.dp).padding(end = 8.dp))
                    if (votes.isEmpty()) Text("no votes", color = Palette.muted, style = MaterialTheme.typography.bodyMedium)
                    else Column {
                        votes.forEach { v ->
                            Row {
                                Text(signed(v.value), color = voteColor(v.value), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(32.dp))
                                Text(v.account.label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        if (c.submitRequirements.isNotEmpty()) {
            item {
                SectionTitle("Submit requirements", pad)
                FlowRow(pad, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    c.submitRequirements.forEach { sr ->
                        when (sr.status) {
                            "SATISFIED", "OVERRIDDEN", "FORCED" -> Text("✔ ${sr.name}", color = Palette.green)
                            "NOT_APPLICABLE" -> Text("– ${sr.name}", color = Palette.muted)
                            else -> Text("✘ ${sr.name}", color = Palette.red)
                        }
                    }
                }
            }
        }

        val live = state.liveRuns
        if (live.isNotEmpty()) {
            item { SectionTitle("CI · patch set ${state.revision} · live", pad) }
            items(live, key = { "live:${it.pipeline}" }) { r -> LiveRunCard(r, state.zuulStatusPage, pad) }
        }
        if (ciReports.isNotEmpty()) {
            item { SectionTitle("CI · patch set ${ciReports.first().patchSet}" + if (live.isNotEmpty()) " · last results" else "", pad) }
            items(ciReports, key = { "ci:${it.messageId}" }) { r -> CiReportCard(r, pad) }
        }

        item {
            SectionTitle("People", pad)
            Column(pad) {
                c.reviewers["REVIEWER"]?.takeIf { it.isNotEmpty() }?.let { Meta("reviewers", it.joinToString(", ") { a -> a.label }) }
                c.reviewers["CC"]?.takeIf { it.isNotEmpty() }?.let { Meta("cc", it.joinToString(", ") { a -> a.label }) }
                if (c.attentionSet.isNotEmpty()) {
                    Meta("attention", c.attentionSet.values.joinToString("\n") { "${it.account.label}: ${resolvePlaceholders(it.reason, c)}" })
                }
            }
        }

        if (state.related.isNotEmpty()) {
            val related = state.related
            item { SectionTitle("Relation chain (${related.size})", pad) }
            itemsIndexed(related, key = { _, r -> "rel:${r.changeNumber}" }) { i, r ->
                val color = chainColor(related.last().changeNumber)
                val current = r.changeNumber == c.number
                val outdated = r.revisionNumber != r.currentRevisionNumber
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !current) { onOpenChange(r.project.ifEmpty { c.project }, r.changeNumber) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${related.size - i}/${related.size}", style = Mono, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                    Text(
                        r.commit.subject,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        color = if (r.status == "MERGED" || r.status == "ABANDONED") Palette.muted else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    when {
                        r.status == "MERGED" -> Badge("merged", Palette.green)
                        r.status == "ABANDONED" -> Badge("abandoned", Palette.red)
                        outdated -> Badge("needs rebase", Palette.yellow)
                    }
                }
            }
        }

        rev?.commit?.let { commit ->
            item {
                SectionTitle("Commit message · patch set ${rev.number} · ${rev.uploader.label}", pad)
                // Sized so a 72-column commit message fits; longer lines wrap.
                // Measured outside Quote, which sizes its bar with intrinsics.
                BoxWithConstraints(pad) {
                    val inner = constraints.maxWidth - with(LocalDensity.current) { QUOTE_INSET.roundToPx() }
                    val code = rememberCodeStyle(inner, COMMIT_COLUMNS)
                    Quote { LinkText(commit.message.trimEnd(), style = code.text) }
                }
            }
        }

        rev?.files?.let { files ->
            val paths = orderedPaths(files.keys).filter { it != "/COMMIT_MSG" }
            val unresolved = state.shownThreads.count { it.unresolved && it.path != "/PATCHSET_LEVEL" }
            item {
                Row(pad, verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(
                        "Files (${paths.size}) · +${c.insertions} -${c.deletions}" + if (unresolved > 0) " · $unresolved unresolved" else "",
                        Modifier.weight(1f),
                    )
                    TextButton(onClick = { onFile(null) }, modifier = Modifier.padding(top = 12.dp)) { Text("Open diff") }
                }
            }
            items(paths) { p ->
                val f = files.getValue(p)
                val count = state.shownThreads.count { it.path == p }
                Row(Modifier.fillMaxWidth().clickable { onFile(p) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        f.status, style = Mono, fontWeight = FontWeight.Bold, modifier = Modifier.width(18.dp),
                        color = when (f.status) { "A" -> Palette.green; "D" -> Palette.red; else -> Palette.yellow },
                    )
                    Text(
                        if (f.oldPath.isNotEmpty()) "${f.oldPath} → $p" else displayPath(p),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (count > 0) {
                        Icon(Icons.AutoMirrored.Outlined.Comment, "comments", tint = Palette.muted, modifier = Modifier.size(14.dp))
                        Text(" $count  ", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                    }
                    if (f.binary) Text("binary", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                    else {
                        Text("+${f.linesInserted}", style = MaterialTheme.typography.labelSmall, color = Palette.green)
                        Gap(4)
                        Text("-${f.linesDeleted}", style = MaterialTheme.typography.labelSmall, color = Palette.red)
                    }
                }
            }
        }

        // Every comment is listed under its message; unresolved patch set
        // comments also show here, where they can be marked done.
        val patchSetThreads = state.threads.filter { it.path == "/PATCHSET_LEVEL" && it.unresolved }
        if (patchSetThreads.isNotEmpty()) {
            item { SectionTitle("Unresolved patch set comments", pad) }
            items(patchSetThreads) { t ->
                ThreadCard(t, c, canWrite, withContext = false, onReply = { onReply(t) }, onDone = { onDone(t) }, modifier = pad.padding(bottom = 8.dp))
            }
        }

        if (humans.isNotEmpty()) {
            item { SectionTitle("Messages (${humans.size})", pad) }
            items(humans, key = { it.id }) { MessageItem(it, c, state, canWrite, automated = false, onReply = onReply, modifier = pad) }
        }
        if (bots.isNotEmpty()) {
            item {
                TextButton(onClick = { state.showBots = !state.showBots }, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text((if (state.showBots) "Hide" else "Show") + " automated messages (${bots.size})")
                }
            }
            if (state.showBots) items(bots, key = { it.id }) { MessageItem(it, c, state, canWrite, automated = true, onReply = onReply, modifier = pad) }
        }
        item { Gap(48) }
    }
}

@Composable
private fun Meta(label: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.width(90.dp))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Quote(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Column(
            Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                .fillMaxWidth().padding(8.dp),
        ) { content() }
    }
}

private val jobResult = Regex("""\b(SUCCESS|FAILURE|POST_FAILURE|RETRY_LIMIT|TIMED_OUT|NODE_FAILURE|ERROR|SKIPPED|ABORTED)\b""")

@Composable
private fun MessageItem(
    msg: ChangeMessageInfo, c: ChangeInfo, state: ChangeState, canWrite: Boolean, automated: Boolean,
    onReply: (Thread) -> Unit, modifier: Modifier,
) {
    val comments = state.messageComments[msg.id].orEmpty()
    Column(modifier.padding(bottom = 12.dp)) {
        val meta = buildString {
            append(msg.date?.let(dateFormat::format) ?: "")
            append(" · ").append(ageText(msg.date))
            if (msg.revisionNumber > 0) append(" · PS").append(msg.revisionNumber)
            if (msg.tag.isNotEmpty()) append(" · ").append(msg.tag.removePrefix("autogenerated:"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(msg.author?.label ?: "Gerrit", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
                color = if (automated) Palette.muted else MaterialTheme.colorScheme.onSurface)
            Gap()
            Text(meta, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val text = resolvePlaceholders(msg.message.trim().let { if (comments.isNotEmpty()) withoutCommentCount(it) else it }, c)
        Quote(Modifier.padding(top = 4.dp)) {
            if (automated) {
                text.lines().forEach { line ->
                    val result = jobResult.find(line)?.value
                    LinkText(
                        line, style = Mono,
                        color = when (result) {
                            null -> MaterialTheme.colorScheme.onSurface
                            "SUCCESS" -> Palette.green
                            "SKIPPED", "ABORTED" -> Palette.muted
                            else -> Palette.red
                        },
                    )
                }
            } else LinkText(text, style = MaterialTheme.typography.bodyMedium)
            comments.forEach { cm ->
                val thread = state.threads.firstOrNull { t -> t.comments.any { it.id == cm.id } }
                MessageComment(cm, c, onClick = thread?.takeIf { canWrite }?.let { t -> { onReply(t) } })
            }
        }
    }
}

/** A comment as posted with a message: where it is, the line it is on, and the text. Tap to reply. */
@Composable
private fun MessageComment(cm: CommentInfo, c: ChangeInfo, onClick: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        val where = when (cm.path) {
            "/PATCHSET_LEVEL" -> "Patch set ${cm.patchSet}"
            else -> displayPath(cm.path).substringAfterLast('/') + (if (cm.line > 0 || cm.range != null) ":" + commentLocation(cm).removePrefix("L") else "") +
                (if (cm.side == "PARENT") " base" else "") + " · PS${cm.patchSet}"
        }
        Text(where, style = MaterialTheme.typography.labelMedium, color = Palette.yellow, maxLines = 1, overflow = TextOverflow.Ellipsis)
        cm.context.firstOrNull { inRange(cm, it.lineNumber) }?.let { cl ->
            Text(
                cl.text.replace("\t", "    ").trim(), style = Mono, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
        LinkText(resolvePlaceholders(cm.message.trim(), c), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * The latest result of one CI pipeline: its summary (tap for the buildset),
 * failed jobs each linking to its build, and passed jobs folded.
 */
@Composable
private fun CiReportCard(r: CiReport, modifier: Modifier) {
    val uri = LocalUriHandler.current
    var showPassed by remember(r.messageId) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = r.buildset.isNotEmpty()) { uri.openUri(r.buildset) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (r.failing) "✘" else "✔", color = if (r.failing) Palette.red else Palette.green, fontWeight = FontWeight.Bold)
            Gap(6)
            Text(
                buildString {
                    append(r.author)
                    if (r.pipeline.isNotEmpty()) append(" · ").append(r.pipeline)
                    append(" · ").append(r.jobs.size - r.failed.size).append("/").append(r.jobs.size).append(" passed")
                },
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
            )
            Text(ageText(r.date), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
        }
        r.failed.forEach { job -> CiJobRow(job) { uri.openUri(job.url) } }
        if (r.passed.isNotEmpty()) {
            Text(
                (if (showPassed) "Hide" else "Show") + " ${r.passed.size} passed",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { showPassed = !showPassed }.padding(start = 20.dp, top = 4.dp, bottom = 4.dp),
            )
            if (showPassed) r.passed.forEach { job -> CiJobRow(job) { uri.openUri(job.url) } }
        }
    }
}

@Composable
private fun CiJobRow(job: CiJob, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            job.name, style = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            color = if (job.nonVoting) Palette.muted else MaterialTheme.colorScheme.onSurface,
        )
        Gap(6)
        Text(
            job.result + (if (job.duration.isNotEmpty()) " · ${job.duration}" else "") + (if (job.nonVoting) " · nv" else ""),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                job.result == "SUCCESS" -> Palette.green
                job.passed -> Palette.muted
                job.nonVoting -> Palette.yellow
                else -> Palette.red
            },
        )
    }
}

/**
 * A run in progress in Zuul: how far it is, then every job not passed yet
 * (queued, running with its progress, or failed), passed jobs folded.
 */
@Composable
private fun LiveRunCard(r: LiveRun, statusPage: String?, modifier: Modifier) {
    val uri = LocalUriHandler.current
    var showPassed by remember(r.pipeline) { mutableStateOf(false) }
    val passed = r.jobs.filter { it.state == LiveState.DONE && it.passed }
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = statusPage != null) { statusPage?.let(uri::openUri) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (r.failing) Text("✘", color = Palette.red, fontWeight = FontWeight.Bold)
            else CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = LiveColors.running)
            Gap(6)
            Text(
                "Zuul · ${r.pipeline.ifEmpty { "queued" }} · ${r.done}/${r.jobs.size} done" + if (r.ahead) " · behind others" else "",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            )
        }
        r.jobs.filterNot { it in passed }.forEach { job -> LiveJobRow(job) { job.url?.let(uri::openUri) } }
        if (passed.isNotEmpty()) {
            Text(
                (if (showPassed) "Hide" else "Show") + " ${passed.size} passed",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { showPassed = !showPassed }.padding(start = 20.dp, top = 4.dp, bottom = 4.dp),
            )
            if (showPassed) passed.forEach { job -> LiveJobRow(job) { job.url?.let(uri::openUri) } }
        }
    }
}

/** The user script's colours: queued blue, running orange, passed green, failed red (orange when non-voting). */
private object LiveColors {
    val queued = Color(0xFF6495ED)
    val running = Color(0xFFFF9800)
}

@Composable
private fun LiveJobRow(job: LiveJob, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = job.url != null, onClick = onClick).padding(start = 20.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            job.name, style = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            color = if (job.voting) MaterialTheme.colorScheme.onSurface else Palette.muted,
        )
        Gap(6)
        val (text, color) = when (job.state) {
            LiveState.QUEUED -> "QUEUED" to LiveColors.queued
            LiveState.RUNNING -> ("RUNNING" + (job.progress?.let { " $it%" } ?: "")) to LiveColors.running
            LiveState.DONE -> job.result.orEmpty() to when {
                job.result == "SUCCESS" -> Palette.green
                job.passed -> Palette.muted
                job.voting -> Palette.red
                else -> LiveColors.running
            }
        }
        Text(text + if (job.voting) "" else " · nv", style = MaterialTheme.typography.labelSmall, color = color)
    }
}

private const val COMMIT_COLUMNS = 72

/** Width Quote takes from its content: the bar and the padding on both sides. */
private val QUOTE_INSET = 3.dp + 8.dp * 2

@Composable
fun ThreadCard(t: Thread, change: ChangeInfo?, canWrite: Boolean, withContext: Boolean, onReply: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (t.unresolved) "●" else "✔", color = if (t.unresolved) Palette.red else Palette.green)
                Gap(6)
                Text(
                    commentLocation(t.root) + (if (t.root.side == "PARENT") " base" else "") + " · PS${t.root.patchSet}",
                    style = MaterialTheme.typography.labelMedium, color = Palette.yellow,
                )
            }
            if (withContext && t.root.context.isNotEmpty()) {
                Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(4.dp)) {
                    t.root.context.forEach { cl ->
                        val hit = inRange(t.root, cl.lineNumber)
                        Text(
                            "%4d  %s".format(cl.lineNumber, cl.text.replace("\t", "    ")),
                            style = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (hit) MaterialTheme.colorScheme.onSurface else Palette.muted,
                            fontWeight = if (hit) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
            t.comments.forEach { cm ->
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(cm.author?.label ?: "unknown", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                    Gap(6)
                    Text(ageText(cm.updated), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                }
                LinkText(resolvePlaceholders(cm.message.trim(), change), style = MaterialTheme.typography.bodyMedium)
            }
            if (canWrite) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onReply) { Text("Reply") }
                    if (t.unresolved) TextButton(onClick = onDone) { Text("Done") }
                }
            }
        }
    }
}
