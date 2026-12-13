package examples

import de.pheise.vibemarket.*

// The caller chooses a previously shared Space. A saved contact alone confers no rights.
suspend fun friendFeed(session: SharedSpaceSession, friendDid: String, type: String): SpacePage =
    session.openSharedSpace(friendDid, type)
        .records(setOf(Category.RUNNING.collection), authorDid = friendDid)

suspend fun clubFeed(session: SharedSpaceSession, groupDid: String, type: String): SpacePage {
    val board = session.openSharedSpace(groupDid, type)
    val members = session.openSharedSpace(groupDid, "org.atgrp.members")
    return board.moderatedRecords(setOf(Category.RUNNING.collection), setOf(members, board))
}
