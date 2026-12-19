package fr.amorin.gorritoid.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.lazy.LazyListState
import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.amorin.gorritoid.data.AccountInfo
import fr.amorin.gorritoid.data.Anchor
import fr.amorin.gorritoid.data.ChainPos
import fr.amorin.gorritoid.data.ChangeInfo
import fr.amorin.gorritoid.data.RelatedChange
import fr.amorin.gorritoid.data.chainPositions
import fr.amorin.gorritoid.data.commentsByMessage
import fr.amorin.gorritoid.data.withoutVotesFrom
import fr.amorin.gorritoid.data.LiveRun
import fr.amorin.gorritoid.data.ZuulClient
import fr.amorin.gorritoid.data.ZuulException
import fr.amorin.gorritoid.data.liveRuns
import fr.amorin.gorritoid.data.zuulTenant
import fr.amorin.gorritoid.data.groupChains
import fr.amorin.gorritoid.data.CommentInfo
import fr.amorin.gorritoid.data.CommentInput
import fr.amorin.gorritoid.data.DiffInfo
import fr.amorin.gorritoid.data.DiffRow
import fr.amorin.gorritoid.data.FileInfo
import fr.amorin.gorritoid.data.Filter
import fr.amorin.gorritoid.data.GerritClient
import fr.amorin.gorritoid.data.ReviewInput
import fr.amorin.gorritoid.data.Settings
import fr.amorin.gorritoid.data.SettingsStore
import fr.amorin.gorritoid.data.StatusFilter
import fr.amorin.gorritoid.data.Thread
import fr.amorin.gorritoid.data.anchorOf
import fr.amorin.gorritoid.data.changeId
import fr.amorin.gorritoid.data.diffRows
import fr.amorin.gorritoid.data.expandFold
import fr.amorin.gorritoid.data.threads
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface Screen {
    data object Setup : Screen
    data class Changes(val state: ListState) : Screen
    data class Change(val state: ChangeState) : Screen
    data class Diff(val state: PatchSetState) : Screen
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    var settings by mutableStateOf(store.load())
        private set
    var client = clientFor(settings)
        private set
    var self by mutableStateOf<AccountInfo?>(null)
        private set
    val stack = mutableStateListOf<Screen>()
    var message by mutableStateOf<String?>(null)

    private val scopes = mutableMapOf<Screen, CoroutineScope>()

    init {
        if (settings.configured) start() else stack += Screen.Setup
    }

    private fun clientFor(s: Settings) = GerritClient(s.url, s.username, s.token)

    private fun childScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))

    private fun push(make: (CoroutineScope) -> Screen) {
        val scope = childScope()
        val screen = make(scope)
        scopes[screen] = scope
        stack += screen
    }

    private fun start() {
        stack.toList().forEach { scopes.remove(it)?.cancel() }
        stack.clear()
        self = null
        if (client.authenticated) viewModelScope.launch { self = runCatching { client.self() }.getOrNull() }
        push { Screen.Changes(ListState(it, client, effectiveFilters(settings, client.authenticated), settings.hiddenVoters, ::report)) }
    }

    fun saveSettings(s: Settings, onError: (String) -> Unit) {
        val candidate = clientFor(s)
        viewModelScope.launch {
            runCatching {
                if (candidate.authenticated) candidate.self() else candidate.queryChanges("status:open", 1)
            }.onSuccess {
                store.save(s)
                settings = store.load()
                client = clientFor(settings)
                start()
            }.onFailure { onError(it.message ?: it.toString()) }
        }
    }

    fun openSetup() {
        stack += Screen.Setup
    }

    fun openChange(project: String, number: Int) = push {
        Screen.Change(ChangeState(it, client, project, number, settings, ::report) {
            stack.filterIsInstance<Screen.Changes>().forEach { s -> s.state.markStale() }
        }.also(ChangeState::load))
    }

    fun openDiff(change: ChangeState, path: String?) = push {
        Screen.Diff(PatchSetState(it, change, path).also { d -> d.load() })
    }

    /**
     * Opens a change linked from another one (its relation chain) in place of
     * it and of any diff above it, so back still returns to the list.
     */
    fun openLinkedChange(project: String, number: Int) {
        while (stack.lastOrNull().let { it is Screen.Change || it is Screen.Diff }) {
            scopes.remove(stack.removeAt(stack.lastIndex))?.cancel()
        }
        openChange(project, number)
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        val top = stack.removeAt(stack.lastIndex)
        scopes.remove(top)?.cancel()
        (stack.lastOrNull() as? Screen.Changes)?.state?.refreshIfStale()
        return true
    }

    fun report(text: String) {
        message = text
    }
}

private val needsSignIn = Regex("""\bself\b|\b(is|has):(starred|star|draft|watched|attention|reviewed)\b""")

/** Tabs to show; without credentials, queries Gerrit refuses to anonymous users are dropped. */
fun effectiveFilters(s: Settings, authenticated: Boolean): List<Filter> {
    val filters = if (authenticated) s.filters else s.filters.filterNot { needsSignIn.containsMatchIn(it.query) }
    return filters.ifEmpty { Settings.ANONYMOUS_FILTERS }
}

private const val PAGE = 25

class ListState(
    private val scope: CoroutineScope,
    val client: GerritClient,
    val filters: List<Filter>,
    private val hiddenVoters: List<String>,
    private val report: (String) -> Unit,
) {
    /** Kept here, not in the screen, so the list stays put while a change is open. */
    val listState = LazyListState()

    var tab by mutableStateOf(0)
        private set
    var status by mutableStateOf(StatusFilter.OPEN)
        private set
    var search by mutableStateOf<String?>(null)
        private set

    /** The search bar is shown in place of the tabs; kept here so it survives opening a change. */
    var searchOpen by mutableStateOf(false)
        private set
    var searchText by mutableStateOf(TextFieldValue(""))

    /** Changes in the server's order; [changes] is the same list with chains grouped. */
    private var raw by mutableStateOf<List<ChangeInfo>>(emptyList())
    var chains by mutableStateOf<Map<Int, ChainPos>>(emptyMap())
        private set
    val changes by derivedStateOf { groupChains(raw, chains) }

    /** Colour slot of each chain by order of appearance, so chains next to each other differ. */
    val chainSlots by derivedStateOf {
        changes.mapNotNull { chains[it.number]?.base }.distinct().withIndex().associate { (i, base) -> base to i }
    }

    var loading by mutableStateOf(false)
        private set

    /** A pull to refresh is running: the indicator shows until it ends, and hides only on that change. */
    var pulling by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var stale = false
    private var job: Job? = null

    /** When each change's chain was looked up, by the change's update time then. */
    private val chainsSeen = mutableMapOf<Int, Instant?>()

    val query: String get() = search ?: filters.getOrNull(tab)?.query.orEmpty()
    val hasMore get() = raw.lastOrNull()?.moreChanges == true

    init {
        refresh()
    }

    fun selectTab(i: Int) {
        tab = i
        search = null
        listState.requestScrollToItem(0)
        refresh()
    }

    fun selectStatus(s: StatusFilter) {
        status = s
        listState.requestScrollToItem(0)
        refresh()
    }

    fun openSearch() {
        searchText = TextFieldValue(query, TextRange(query.length))
        searchOpen = true
    }

    /** Back to the tabs, reloading the current tab if a search had replaced it. */
    fun closeSearch() {
        searchOpen = false
        if (search != null) selectTab(tab)
    }

    fun runSearch(q: String) {
        search = q.trim().ifEmpty { null }
        listState.requestScrollToItem(0)
        refresh()
    }

    /**
     * Applies a change that may reorder the list, keeping the screen where it
     * was: by default the list follows the first visible change, which jumps
     * to the top when that change was just updated.
     */
    private fun keepPosition(update: () -> Unit) {
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        update()
    }

    fun pullRefresh() {
        pulling = true
        refresh()
    }

    fun refresh() {
        job?.cancel()
        loading = true
        error = null
        stale = false
        job = scope.launch {
            runCatching { client.queryChanges(status.apply(query), PAGE) }
                .onSuccess {
                    keepPosition { raw = it.map { c -> withoutVotesFrom(c, hiddenVoters) } }
                    loadChains()
                }
                .onFailure { if (it is CancellationException) throw it else error = it.message }
            loading = false
            pulling = false
        }
    }

    fun loadMore() {
        if (loading || !hasMore) return
        loading = true
        job = scope.launch {
            runCatching { client.queryChanges(status.apply(query), PAGE, raw.size) }
                .onSuccess { more ->
                    raw = raw + more.filter { m -> raw.none { it.id == m.id } }.map { c -> withoutVotesFrom(c, hiddenVoters) }
                    loadChains()
                }
                .onFailure { if (it is CancellationException) throw it else error = it.message }
            loading = false
        }
    }

    /**
     * Looks up the relation chain of listed changes not seen yet or updated
     * since; one answer places every listed member of that chain.
     */
    private fun loadChains() {
        val listed = raw.associateBy { it.number }
        val todo = raw.filter { !chainsSeen.containsKey(it.number) || chainsSeen[it.number] != it.updated }
        if (todo.isEmpty()) return
        val gate = Semaphore(8)
        todo.forEach { c ->
            scope.launch {
                gate.withPermit {
                    if (chainsSeen[c.number] == c.updated && chainsSeen.containsKey(c.number)) return@withPermit
                    val related = runCatching { client.related(c.key) }.getOrNull() ?: return@withPermit
                    val found = chainPositions(related, listed.keys)
                    chainsSeen[c.number] = c.updated
                    found.keys.forEach { n -> chainsSeen[n] = listed[n]?.updated }
                    keepPosition { chains = (chains - c.number) + found }
                }
            }
        }
    }

    fun markStale() {
        stale = true
    }

    fun refreshIfStale() {
        if (stale) refresh()
    }

    fun toggleStar(c: ChangeInfo) {
        val want = !c.starred
        raw = raw.map { if (it.id == c.id) it.copy(starred = want) else it }
        scope.launch {
            runCatching { client.setStarred(c.key, want) }.onFailure {
                raw = raw.map { x -> if (x.id == c.id) x.copy(starred = !want) else x }
                report("Star failed: ${it.message}")
            }
        }
    }
}

class ChangeState(
    private val scope: CoroutineScope,
    val client: GerritClient,
    val project: String,
    val number: Int,
    val settings: Settings,
    private val report: (String) -> Unit,
    private val changed: () -> Unit,
) {
    val id = changeId(project, number)
    /** Kept here so the page stays put while the diff is open. */
    val listState = LazyListState()

    var change by mutableStateOf<ChangeInfo?>(null)
        private set
    var threads by mutableStateOf<List<Thread>>(emptyList())
        private set

    /** Comments by the id of the change message that posted them. */
    var messageComments by mutableStateOf<Map<String, List<CommentInfo>>>(emptyMap())
        private set

    /** Jobs of the change running or queued in Zuul now, refreshed while the page is open. */
    var liveRuns by mutableStateOf<List<LiveRun>>(emptyList())
        private set

    /** Zuul's own status page for the change, while it has [liveRuns]. */
    var zuulStatusPage by mutableStateOf<String?>(null)
        private set
    private var zuulJob: Job? = null

    /** The relation chain, top first; empty when the change stands alone. */
    var related by mutableStateOf<List<RelatedChange>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var posting by mutableStateOf(false)
        private set
    var showBots by mutableStateOf(false)

    /** Older unresolved threads mapped onto the current patch set, by path then comment id. */
    var ported by mutableStateOf<Map<String, Map<String, CommentInfo>>>(emptyMap())
        private set

    val revision: Int get() = change?.currentRevisionInfo?.number ?: 0

    /** Threads that still match the code of the current patch set, plus patch set comments. */
    val shownThreads: List<Thread>
        get() = threads.filter { it.path == "/PATCHSET_LEVEL" || anchorOf(it, revision, 0, ported[it.path].orEmpty()) != null }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                val c = client.changeDetail(id)
                val cs = client.comments(id)
                val rev = c.currentRevisionInfo?.number ?: 0
                val p = runCatching { client.portedComments(id, rev) }.getOrDefault(emptyMap())
                related = runCatching { client.related(id) }.getOrDefault(emptyList()).takeIf { it.size > 1 }.orEmpty()
                change = withoutVotesFrom(c, settings.hiddenVoters)
                ported = p.mapValues { (_, list) -> list.associateBy { it.id } }
                threads = threads(cs)
                messageComments = commentsByMessage(cs)
            }.onFailure { error = it.message }
            loading = false
            watchZuul()
        }
    }

    /**
     * Asks Zuul every [ZUUL_POLL_MS] for the change's jobs while the page is
     * open, as the gerrit_3_zuul_status user script does. When a run ends,
     * reloads the change once to show Zuul's report. Stops on a Zuul that
     * does not know the tenant.
     */
    private fun watchZuul() {
        if (settings.zuulUrl.isBlank() || zuulJob?.isActive == true) return
        val zuul = ZuulClient(settings.zuulUrl)
        zuulJob = scope.launch {
            while (true) {
                val c = change ?: break
                if (c.status != "NEW") {
                    liveRuns = emptyList()
                    break
                }
                val tenant = zuulTenant(c.messages, c.project)
                val result = runCatching { zuul.status(tenant, c.number, revision) }
                if ((result.exceptionOrNull() as? ZuulException)?.status in 400..499) break
                result.getOrNull()?.let { items ->
                    val runs = liveRuns(items, settings.zuulUrl, tenant)
                    val ended = liveRuns.isNotEmpty() && runs.isEmpty()
                    liveRuns = runs
                    zuulStatusPage = "${settings.zuulUrl.trimEnd('/')}/t/$tenant/status/change/${c.number},$revision"
                    if (ended) load()
                }
                delay(ZUUL_POLL_MS)
            }
        }
    }

    fun toggleStar() {
        val c = change ?: return
        change = c.copy(starred = !c.starred)
        scope.launch {
            runCatching { client.setStarred(id, !c.starred) }.onSuccess { changed() }.onFailure {
                change = change?.copy(starred = c.starred)
                report("Star failed: ${it.message}")
            }
        }
    }

    /** Switches the change between work in progress and ready for review, then reloads. */
    fun setWorkInProgress(wip: Boolean) {
        posting = true
        scope.launch {
            runCatching { client.setWorkInProgress(id, wip) }
                .onSuccess {
                    report(if (wip) "Marked work in progress" else "Marked ready for review")
                    changed()
                    load()
                }
                .onFailure { report("Failed: ${it.message}") }
            posting = false
        }
    }

    /** Posts a review on the current patch set, or on [revision], then reloads. */
    fun post(input: ReviewInput, revision: Int = this.revision, done: String, onDone: () -> Unit = {}) {
        posting = true
        scope.launch {
            runCatching { client.setReview(id, revision.toString(), input) }
                .onSuccess {
                    report(done)
                    changed()
                    onDone()
                    load()
                }
                .onFailure { report("Failed: ${it.message}") }
            posting = false
        }
    }

    fun reply(t: Thread, message: String, resolved: Boolean, revision: Int = t.root.patchSet) =
        post(ReviewInput(comments = mapOf(t.path to listOf(t.reply(message, !resolved)))), revision, "Reply posted")

    fun comment(path: String, input: CommentInput, revision: Int) =
        post(ReviewInput(comments = mapOf(path to listOf(input))), revision, "Comment posted")

    fun message(text: String) = post(ReviewInput(message = text), done = "Message posted")

    fun vote(labels: Map<String, Int>, text: String) =
        post(ReviewInput(message = text.ifBlank { null }, labels = labels.ifEmpty { null }), done = "Vote posted")
}

/** One file of the patch set diff; its rows are cached until its inputs change. */
class FileSection(val path: String, val info: FileInfo, private val owner: PatchSetState) {
    var diff by mutableStateOf<DiffInfo?>(null)
    var error by mutableStateOf<String?>(null)
    var expanded by mutableStateOf<Set<Int>>(emptySet())

    private val threads by derivedStateOf { owner.change.threads.filter { it.path == path } }

    private val anchored by derivedStateOf {
        threads.mapNotNull { t -> anchorOf(t, owner.revision, owner.base, owner.change.ported[path].orEmpty())?.let { it to t } }
            .groupBy({ it.first }, { it.second })
    }

    val rows by derivedStateOf {
        val d = diff ?: return@derivedStateOf emptyList()
        expanded.fold(diffRows(d, anchored)) { rows, id -> expandFold(rows, id) }
    }

    val threadCount get() = anchored.values.sumOf { it.size }
}

/** Every file of the current patch set in one list, commit message first, then by path. */
class PatchSetState(
    private val scope: CoroutineScope,
    val change: ChangeState,
    val startPath: String?,
) {
    var base by mutableStateOf(0)
        private set
    var files by mutableStateOf<List<FileSection>>(emptyList())
        private set
    private var job: Job? = null

    val revision get() = change.revision
    val loading get() = files.any { it.diff == null && it.error == null }

    fun load() {
        job?.cancel()
        val info = mapOf("/COMMIT_MSG" to FileInfo(status = "")) + change.change?.currentRevisionInfo?.files.orEmpty()
        files = orderedPaths(info.keys).map { FileSection(it, info.getValue(it), this) }
        val base = base
        job = scope.launch {
            val gate = Semaphore(6)
            val first = files.filter { it.path == startPath } + files.filter { it.path != startPath }
            first.forEach { f ->
                launch {
                    gate.withPermit {
                        runCatching { change.client.diff(change.id, revision, f.path, base) }
                            .onSuccess { f.diff = it }
                            .onFailure { f.error = it.message ?: it.toString() }
                    }
                }
            }
        }
    }

    fun selectBase(b: Int) {
        if (b == base) return
        base = b
        load()
    }

    fun canComment(line: DiffRow.Line) = line.b != null || (base == 0 && line.a != null)

    /** A new comment on a line, or null when that side takes no comments (an older patch set). */
    fun commentInput(line: DiffRow.Line, message: String): CommentInput? = when {
        line.b != null -> CommentInput(line = line.b, message = message, unresolved = true)
        base == 0 && line.a != null -> CommentInput(side = "PARENT", line = line.a, message = message, unresolved = true)
        else -> null
    }
}

/** Commit message first, then files by path; the merge list is left out. */
fun orderedPaths(paths: Collection<String>): List<String> =
    paths.filter { it != "/MERGE_LIST" }.sortedWith(compareBy({ it != "/COMMIT_MSG" }, { it }))

private const val ZUUL_POLL_MS = 10_000L
