package de.pheise.vibemarket

import java.time.Instant

/** Consume continuations, retaining only the latest authorized snapshot and its errors. */
suspend fun SharedSpace.allRecords(
    collections: Set<String>,
    authorDid: String? = null,
    moderation: suspend () -> SpaceFilter = { SpaceFilter() }
): SpacePage = session.bound {
    var page = records(collections, authorDid, moderation)
    while (page.hasMore) page = checkNotNull(page.next())
    page
}

class IncompleteSource internal constructor(val status: LibraryStatus) : Exception("Incomplete Space read: $status")

internal fun SpacePage.complete(): List<SpaceRecord> {
    if (status != LibraryStatus.OK) throw IncompleteSource(status)
    if (hasMore) throw IncompleteSource(LibraryStatus.PARTIAL)
    return visibleRecords
}

/** Read the authority's active takedowns in every required Space before each batch. */
suspend fun SharedSpace.moderatedRecords(
    collections: Set<String>, sources: Set<SharedSpace>, authorDid: String? = null
): SpacePage {
    val required = sources.toSet()
    require(required.isNotEmpty() && required.all { it.session === session })
    return allRecords(collections, authorDid) {
        val blocked = mutableSetOf<String>()
        val hidden = mutableSetOf<String>()
        for (source in required) {
            val labels = source.allRecords(setOf("com.atproto.label.record"), source.authorityDid).complete()
            for (row in labels) {
                val label = row.value
                val target = label.get("uri") as String
                require(target.isNotBlank())
                if (label.get("val") as String != "!takedown") continue
                if (label.has("exp") && Instant.parse(label.getString("exp")) <= Instant.now()) continue
                val account = target.removePrefix("at://").removePrefix(source.uri + "/").removePrefix(uri + "/")
                if (validDid(account)) blocked.add(account) else hidden.add(target)
            }
        }
        SpaceFilter(blocked, hidden)
    }
}
