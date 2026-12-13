package de.pheise.vibemarket

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class SpaceRecord internal constructor(
    val space: String,
    val authorDid: String,
    val collection: String,
    val rkey: String,
    val value: JSONObject,
    val cid: String?
) {
    val uri = "$space/$authorDid/$collection/$rkey"
}

/** Supply a fresh decision for each page. Throw if required moderation data is missing. */
class SpaceFilter(blockedAuthors: Set<String> = emptySet(), hiddenUris: Set<String> = emptySet()) {
    internal val blocked = blockedAuthors.toSet()
    internal val hidden = hiddenUris.toSet()
}

class SharedSpace internal constructor(
    internal val session: SharedSpaceSession,
    val authorityDid: String,
    val uri: String
) {
    /** One collection uses a server filter. Multiple collections share one pass per repo. */
    suspend fun records(
        collections: Set<String>,
        authorDid: String? = null,
        moderation: suspend () -> SpaceFilter = { SpaceFilter() }
    ): SpacePage {
        require(collections.isNotEmpty() && collections.all(::validNsid))
        require(authorDid == null || validDid(authorDid))
        return SpaceRead(this, collections.toSet(), authorDid, moderation).load()
    }
}

/** Retain the latest page. A successful next/retry supersedes the previous page. */
class SpacePage internal constructor(
    private val reader: SpaceRead,
    val status: LibraryStatus,
    private val delta: List<SpaceRecord>,
    private val visible: List<SpaceRecord>,
    private val failures: Map<String, LibraryStatus>,
    private val more: Boolean,
    private val retryable: Boolean
) {
    private val current get() = reader.current(this)
    val records get() = if (current) delta else emptyList()
    val visibleRecords get() = if (current) visible else emptyList()
    val authorErrors get() = if (current) failures else emptyMap()
    val hasMore get() = current && more
    val canRetry get() = current && retryable
    suspend fun next() = if (hasMore) reader.advance(this, false) else null
    suspend fun retry() = if (canRetry) reader.advance(this, true) else null
}

internal fun Exception.status(): LibraryStatus = when {
    this is CancellationException -> throw this
    this is IncompleteSource -> status
    this is IncompleteWriters -> LibraryStatus.PARTIAL
    this !is VibeError -> LibraryStatus.UNAVAILABLE
    status == 401 || status == 403 || code in setOf(
        "ScopeMissing", "JoinClosed", "AccountNotAuthorized", "AppNotAuthorized", "NotAuthorized", "RepoTakendown", "RepoDeactivated", "RepoSuspended"
    ) ->
        LibraryStatus.DENIED
    code == "SpaceNotFound" -> LibraryStatus.MISSING_SPACE
    else -> LibraryStatus.UNAVAILABLE
}

private data class Source(val did: String, val cursor: String? = null, val cursors: Set<String> = emptySet())
private class ResultPage(
    val source: Source, val rows: List<SpaceRecord> = emptyList(),
    val next: Source? = null, val issue: LibraryStatus? = null
)

internal class SpaceRead(
    private val space: SharedSpace,
    private val collections: Set<String>,
    private val author: String?,
    private val moderation: suspend () -> SpaceFilter
) {
    private val lock = Mutex()
    @Volatile private var latest: SpacePage? = null
    private var started = false
    private val pending = ArrayDeque<Source>()
    private val failed = linkedMapOf<String, Source>()
    private val issues = linkedMapOf<String, LibraryStatus>()
    private val incomplete = mutableSetOf<String>()
    private val visible = linkedMapOf<String, SpaceRecord>()
    private var retryFailedOnly = false

    fun current(page: SpacePage) = !space.session.closed && latest === page

    suspend fun advance(page: SpacePage, retry: Boolean): SpacePage? = lock.withLock {
        if (!current(page)) return null
        load(retry && retryFailedOnly)
    }

    suspend fun load(retry: Boolean = false): SpacePage = space.session.bound {
        try {
            val filter = moderation()
            val access = space.session.authorize(space)
            val writers = if (author == space.authorityDid) setOf(author) else access.writers()
            val allowed = writers.filter { it !in filter.blocked && (author == null || it == author) }
            val active = allowed.toSet()
            val queue = when {
                !started -> allowed.map { Source(it) }
                retry -> failed.values.filter { it.did in active }
                else -> pending.filter { it.did in active }
            }
            val batch = queue.take(4)
            val results = coroutineScope {
                batch.map { source -> async { read(access, source) } }.awaitAll()
            }
            currentCoroutineContext().ensureActive()
            // Commit only after every child has finished, so cancellation never consumes a cursor.
            if (!retry || !started) {
                pending.clear()
                pending.addAll(queue.drop(batch.size))
            } else {
                pending.removeAll { it.did !in active }
            }
            started = true
            retryFailedOnly = true
            failed.keys.retainAll(active)
            issues.keys.retainAll(active)
            incomplete.retainAll(active)
            visible.values.removeAll { it.authorDid !in active || it.uri in filter.hidden }
            val delta = mutableListOf<SpaceRecord>()
            for (result in results) {
                val did = result.source.did
                failed.remove(did)
                issues.remove(did)
                if (did in incomplete) issues[did] = LibraryStatus.PARTIAL
                result.issue?.let { issue ->
                    issues[did] = issue
                    if (issue == LibraryStatus.PARTIAL) incomplete.add(did)
                    if (issue == LibraryStatus.UNAVAILABLE) failed[did] = result.source
                    if (issue == LibraryStatus.DENIED || issue == LibraryStatus.MISSING_SPACE)
                        visible.values.removeAll { it.authorDid == did }
                }
                for (row in result.rows) {
                    if (row.uri in filter.hidden || row.uri in visible) continue
                    visible[row.uri] = row
                    delta.add(row)
                }
                result.next?.let(pending::addLast)
            }
            val status = when {
                issues.isEmpty() -> LibraryStatus.OK
                visible.isNotEmpty() || pending.isNotEmpty() || issues.size < allowed.size -> LibraryStatus.PARTIAL
                else -> issues.values.distinct().singleOrNull() ?: LibraryStatus.PARTIAL
            }
            SpacePage(this, status, delta, visible.values.toList(), issues.toMap(),
                pending.isNotEmpty(), failed.isNotEmpty())
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val status = e.status()
            // Without fresh authority and moderation decisions, expose no previous rows.
            retryFailedOnly = retry
            SpacePage(this, status, emptyList(), emptyList(), emptyMap(), false,
                status == LibraryStatus.UNAVAILABLE || status == LibraryStatus.PARTIAL)
        }.also { latest = it }
    }

    private suspend fun read(access: SpaceAccess, source: Source): ResultPage = try {
        val page = access.records(source.did, collections.singleOrNull(), source.cursor)
        val rows = page.getJSONArray("records")
        require(rows.length() <= 100)
        val accepted = mutableListOf<SpaceRecord>()
        var partial = false
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i)
            val collection = row?.opt("collection") as? String
            if (collection != null && validNsid(collection) && collection !in collections && collections.size > 1) continue
            val key = row?.opt("rkey") as? String
            val value = row?.optJSONObject("value")
            if (collection == null || collection !in collections || key == null || !validKey(key) ||
                value == null || value.opt("\$type") != collection) {
                partial = true
                continue
            }
            val item = SpaceRecord(space.uri, source.did, collection, key, value, row.opt("cid") as? String)
            if ((row.has("uri") && row.opt("uri") != item.uri) ||
                (row.has("repo") && row.opt("repo") != source.did) ||
                (row.has("space") && row.opt("space") != space.uri)) {
                partial = true
            } else accepted.add(item)
        }
        val cursor = try {
            page.cursor()
        } catch (_: ClassCastException) {
            partial = true
            null
        }
        val next = when {
            cursor == null -> null
            cursor in source.cursors || source.cursors.size >= 99 -> { partial = true; null }
            else -> Source(source.did, cursor, source.cursors + cursor)
        }
        ResultPage(source, accepted, next, if (partial) LibraryStatus.PARTIAL else null)
    } catch (e: Exception) {
        ResultPage(source, issue = e.status())
    }
}
