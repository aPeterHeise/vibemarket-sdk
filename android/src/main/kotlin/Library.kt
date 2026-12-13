package de.pheise.vibemarket

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

enum class LibraryStatus { OK, PARTIAL, DENIED, MISSING_SPACE, UNAVAILABLE }

class LibraryRecord internal constructor(
    val identity: String,
    val value: JSONObject,
    val uri: String?,
    val rkey: String?,
    val cid: String?
)

/** Only the new rows on this page. The continuation stays bound to its original client. */
class LibraryPage internal constructor(
    val status: LibraryStatus,
    val records: List<LibraryRecord> = emptyList(),
    private val continuation: (suspend () -> LibraryPage)? = null
) {
    val hasMore get() = continuation != null
    suspend fun next(): LibraryPage? = continuation?.invoke()
}

class PersonalLibrary internal constructor(
    val did: String,
    val memberships: LibraryPage,
    val friends: LibraryPage,
    val activities: LibraryPage
)

private fun JSONObject.stringOrNull(key: String) = (opt(key) as? String)?.takeIf { it.isNotEmpty() }

internal suspend fun libraryPage(
    read: suspend (String?) -> JSONObject,
    field: String? = null,
    cursor: String? = null,
    cursors: Set<String> = emptySet(),
    identities: Set<String> = emptySet()
): LibraryPage {
    currentCoroutineContext().ensureActive()
    val page = try {
        read(cursor)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        return LibraryPage(when {
            e is VibeError && (e.status == 401 || e.status == 403) -> LibraryStatus.DENIED
            e is VibeError && e.code == "SpaceNotFound" && field != "community" -> LibraryStatus.MISSING_SPACE
            else -> LibraryStatus.UNAVAILABLE
        })
    }
    currentCoroutineContext().ensureActive()
    val rows = page.optJSONArray("records") ?: return LibraryPage(LibraryStatus.UNAVAILABLE)
    val seen = identities.toMutableSet()
    val records = mutableListOf<LibraryRecord>()
    val next = page.stringOrNull("cursor")
    var partial = next in cursors || (!page.isNull("cursor") && page.opt("cursor") !is String)
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i)
        val value = row?.optJSONObject("value")
        val uri = row?.stringOrNull("uri")
        val rkey = row?.stringOrNull("rkey")
        val id = if (field == null) rkey ?: uri?.substringAfterLast('/') else value?.stringOrNull(field)
        if (row == null || value == null || id.isNullOrBlank()) {
            partial = true
            continue
        }
        if (seen.add(id)) records.add(LibraryRecord(id, value, uri, rkey, row.stringOrNull("cid")))
    }
    if (partial) return LibraryPage(LibraryStatus.PARTIAL, records)
    if (next == null) return LibraryPage(LibraryStatus.OK, records)
    return LibraryPage(LibraryStatus.OK, records) {
        libraryPage(read, field, next, cursors + next, seen)
    }
}
