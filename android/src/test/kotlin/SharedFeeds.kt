package examples

import de.pheise.vibemarket.*
import java.time.Instant

// The caller chooses a previously shared Space. A saved contact alone confers no rights.
suspend fun friendFeed(session: SharedSpaceSession, friendDid: String, type: String): SpacePage =
    session.openSharedSpace(friendDid, type)
        .records(setOf(Category.RUNNING.collection), authorDid = friendDid)

private suspend fun takedowns(space: SharedSpace): Set<String> {
    var page = space.records(setOf("com.atproto.label.record"), authorDid = space.authorityDid)
    while (page.status == LibraryStatus.OK && page.hasMore) page = checkNotNull(page.next())
    check(page.status == LibraryStatus.OK)
    val blocked = mutableSetOf<String>()
    for (row in page.visibleRecords) {
        val label = row.value
        val target = label.get("uri") as String
        require(target.isNotBlank())
        val expires = if (label.has("exp")) Instant.parse(label.getString("exp")) else null
        if ((label.get("val") as String) == "!takedown" && (expires == null || expires > Instant.now()))
            blocked.add(target)
    }
    return blocked
}

suspend fun clubFeed(session: SharedSpaceSession, groupDid: String, type: String): SpacePage {
    val board = session.openSharedSpace(groupDid, type)
    val members = session.openSharedSpace(groupDid, "org.atgrp.members")
    return board.records(setOf(Category.RUNNING.collection)) {
        // Refresh both sources before each batch. Any failure closes this feed.
        val targets = takedowns(members) + takedowns(board)
        val blocked = targets.map {
            it.removePrefix("at://").removePrefix(members.uri + "/").removePrefix(board.uri + "/")
        }.toSet()
        SpaceFilter(blockedAuthors = blocked, hiddenUris = targets)
    }
}
