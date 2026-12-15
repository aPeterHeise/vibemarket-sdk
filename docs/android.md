# Kotlin · Add a club to an Android app

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Use Android API 26+ with Java 17 and Kotlin 2.2.20 or newer. Download [the Kotlin JAR](https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/vibemarket-0.7.0.jar) into app/libs. Android supplies org.json. The standalone Java JAR is for servers.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(files("libs/vibemarket-0.7.0.jar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
```

Add the INTERNET permission to AndroidManifest.xml. In a coroutine, make a **read-only** check with a development app password obtained out of band. Do not put credentials in the APK.

```kotlin
import de.pheise.vibemarket.*

suspend fun check(handle: String, appPassword: String): Int {
    val sdk = VibeMarket.login(Providers.VIBE, handle, appPassword)
    return sdk.memberships().getJSONArray("records").length()
}
```

For production, launch your AT Protocol OAuth coordinator in a system browser. Build a client from its verified DID and signed request callback. Here signedJson is your adapter, returning JSONObject and throwing for HTTP errors.

**Legacy migration only.** The following direct client uses the mixed Space. New apps should follow the [dedicated Vault example](privacy.md) for this language.

```kotlin
val sdk = VibeMarket(sessionDid) { path, body -> signedJson(path, body) }
// Once, after opting in to private storage
sdk.createPrivateSpace()
sdk.save(Activity.Run(5000, 1500, java.time.LocalDate.parse("2026-06-30")))
sdk.addFriend(friendDid)
val privateList = sdk.friends().getJSONArray("records")
```

Use a lifecycle-aware scope. On a new screen call `sdk.activities(Category.RUNNING)` and check distance is "5000". A failed private request must leave the public feed unchanged.

For a separate group account, call `Providers.createGroup(Providers.GRAIN, ::authorize)`. Your suspending authorize function takes issuer, scope and prompt strings and returns a group-bound VibeMarket. See [provider setup](providers.md) for permissions and consent. For a plain Kotlin JVM project also include org.json:json:20260814.

## Public group profiles

Since Kotlin 0.6.0 a signed-out screen needs only a group DID. Import `de.pheise.vibemarket.*` and call this in a coroutine.

```kotlin
val result = publicGroupProfile(groupDid) // Grain
val card = result.profile
if (card != null) {
    showGroup(card.displayName, card.description, card.joinPolicy)
} else {
    clearGroup()
    showStatus(result.status)
}
```

The example UI functions belong to your app. Treat text as untrusted. Known join policies are `open`, `approval` and `invite`. Never assume an unknown value allows admission.

For another host, pass a trusted HTTPS origin as `host`. For a hostname-level `did:web` on a separate domain, also pass its HTTPS origin in `identityOrigins`. Keep both in app configuration. Never populate them from an invitation link. The SDK checks the DID document and requires its PDS to match the configured host exactly. Invalid DID or origin syntax throws before a network call.

The SDK requests an anonymous credential for `org.atgrp.meta/self`, signs each list request with a fresh exchange key and reads the authority’s records. It returns a profile only after a complete scan with public read explicitly enabled in the published group policy. No OAuth, delegation, public repo fallback or app key management is needed. A private profile may give `DENIED` or `MISSING_SPACE`. Incomplete or unavailable metadata also returns no profile. The directory and host can observe lookups.

## Group participation

Use the verified **personal** login. Keep the group administration account separate. For Grain and a group with a PLC DID, start with the following code.

```kotlin
val session = sdk.sharedSpaces(setOf(Providers.GRAIN))
val group = session.group(groupDid)
val current = group.status()
```

For another host add it to the session allowlist and pass it to `group(groupDid, host)`. Add any separate web DID origin to the allowlist. The service DID defaults to `did:web:<host>`. Supply `serviceDid` explicitly when different. The SDK checks it against `describeServer` before obtaining a short-lived personal service token bound to the host’s `#atgrp` service and the exact method. OAuth headers stay on the personal PDS.

| User action | Call | Result on success |
| --- | --- | --- |
| Check membership | `group.status()` | `NOT_MEMBER`, `NEEDS_CONFIRMATION` or `CONFIRMED` from the group membership and personal confirmation |
| Ask to join | `group.requestJoin(message)` | `REQUEST_PENDING` or admission requiring a confirmation check. The message is optional and goes to the group. |
| Accept admission | `group.confirm()` | Checks both sides first and puts the personal confirmation at `self` only if needed. |
| Withdraw the request | `group.cancelJoinRequest()` | `REQUEST_CANCELLED` |
| Leave | `group.leave()` | `LEFT` after removing the group membership and personal confirmation |

Make each change on an explicit user action. Check `MembershipResult.status` before interpreting `state`. Handle `DENIED`, `UNAVAILABLE`, `MISSING_SPACE` and `PARTIAL` separately. A concealed members Space cannot establish whether a request is pending. Keep the pending response in your UI until the next successful check. If leave reports `CLEANUP_REQUIRED`, retry only `group.removeConfirmation()`. Close the session and clear all app-held data on logout.

Request only the needed permissions alongside `atproto`. For example, replace the fictional DID below. Each line is a separate scope. Restrict RPC audiences to the host service if the provider supports it.

```text
space:org.atgrp.members?authority=did:web:group.example.com&skey=self&collection=org.atgrp.confirmation&action=read&action=create&action=update&action=delete
rpc:org.atgrp.requestJoin?aud=*
rpc:org.atgrp.cancelJoinRequest?aud=*
rpc:org.atgrp.leaveGroup?aud=*
```

`read` grants access to the entire authorized Space. The membership check may receive other membership rows in transit. It retains only the caller’s match. Preserve XRPC errors as `VibeError(status, code)` so the SDK can distinguish a missing confirmation from denied access.

## Moderated snapshots and private writes

Configure the session with the authority, writer and identity origins as in [shared reads](#read-a-shared-space). Use the same signed session for all sources.

```kotlin
val album = session.openSharedSpace(groupDid, "org.example.album", "weekends")
val members = session.openSharedSpace(groupDid, "org.atgrp.members")
val snapshot = album.moderatedRecords(setOf("org.example.photo"), setOf(members, album))
val photos = snapshot.visibleRecords
```

Use `visibleRecords` from the returned page and inspect `status` and `authorErrors`. The SDK refreshes each source’s authority-authored account and record takedowns before every batch. If a required source is incomplete, no rows are exposed. A failed writer can yield a partial snapshot. `allRecords(collections, authorDid, moderation)` supports custom moderation. Omitting its callback applies no label rules. Both calls consume continuations within the [reader limits](#transport-and-limits). They have no live revocation stream. Reopen to refresh.

For a **private** album, persist a stable key before attempting the first write. The app supplies `review`, a suspending function that shows the exact `SpaceWriteReview.payload`, operation, account and destination, then returns the user’s decision. Define separate handlers for saving and removing a photo.

```kotlin
suspend fun savePhoto(key: String, photo: org.json.JSONObject, review: suspend (SpaceWriteReview) -> Boolean) =
    album.put("org.example.photo", key, photo, review)

suspend fun removePhoto(key: String, review: suspend (SpaceWriteReview) -> Boolean) =
    album.delete("org.example.photo", key, review)
```

Supply a schema-valid record with matching `$type`. Both calls return the same URI for the same Space, signed DID, collection and key. Request matching `create`, `update` and/or `delete` permissions plus access to check the policy. For another authority this requires Space `read` and a published policy. A declined review, missing policy, unsupported policy or public read prevents the write. Handle exceptions and keep drafts local. No automatic retries or public fallback occur.

Policy checks and writes are separate requests. An administrator can change the audience during or after a write. Private Spaces use access permissions and lack end-to-end encryption. Keep sensitive data out of group records. Deleting a record cannot recall copies already read.

## Open a library

**Deprecated.** Use this section only to migrate existing mixed libraries. For new apps use [Vault](privacy.md) for full access to a dedicated Space or [managed transfers](features.md) for selected records.

In a lifecycle-aware coroutine after OAuth, replace the count scan and manual page loop with one library. Keep the current page in screen state.

```kotlin
val library = sdk.openLibrary(Category.RUNNING)
val clubs = library.memberships
val contacts = library.friends
var runs = library.activities

// Call on a Load more action, once at a time
suspend fun moreRuns(): List<LibraryRecord> {
    val page = runs.next() ?: return emptyList()
    runs = page
    return page.records
}
```

Render `runs.records` first. Each row has an identity and its original JSON value. Append the new rows from each tap and inspect `runs.status` even if there are no rows. Enable the button only when `runs.hasMore`. Handle `LibraryStatus.MISSING_SPACE` with a separate opt-in. The app owns consent, translations, formatting, local run IDs, ranking and audience selection. Rethrow coroutine cancellation in the signed adapter and preserve HTTP failures as `VibeError(status, code)`.

See [page statuses and privacy](people.md#1-open-the-library) and [all nine schemas](schemas.md).

**Next** · [Find people, add friends and recover memberships](people.md).

## Read a shared Space

**Available in the Kotlin JAR from v0.4.0.** Use the installation steps above or build locally with `android/gradlew -p android test jar`.

Use this for an existing share after the participant signs in with [read permission](providers.md#read-an-existing-shared-space). Keep one reader per login, bound to that login’s signed adapter. Configure the allowed HTTPS origins yourself. Include the authority’s PDS, each supported author PDS and any `did:web` identity origins. The example uses fictional hosts.

```kotlin
val session = sdk.sharedSpaces(setOf(
    "https://group.example.com", "https://b.example.com", "https://c.example.com"
))
val board = session.openSharedSpace("did:web:group.example.com", "org.example.board", key = "self")
var page = board.records(setOf("org.example.photo"))

// Run one action at a time in the signed-in screen's coroutine scope.
suspend fun update(retry: Boolean): List<SpaceRecord> {
    val result = if (retry) page.retry() else page.next()
    if (result != null) page = result
    return page.visibleRecords
}
```

Render `page.visibleRecords` initially and replace the list on each update. This removes rows from blocked, revoked or removed authors. `records` contains only newly accepted rows. Each row exposes `space`, `authorDid`, `collection`, `rkey`, `uri`, `value` and an optional `cid`. The full URI identifies the record across authors and collections. Validate the JSON against your app’s schema before rendering. Display names, sorting and audience choices stay in the app.

- Use `authorDid = friendDid` for one author. The authority’s own repo can be queried directly. For other writers the reader checks the authority’s paginated writer set first. One collection is filtered remotely. Selecting several reads a mixed page and filters it locally, so the app may receive other private data in transit.
- Inspect `status` and `authorErrors`. Only show an empty state for `OK` with no visible rows and no continuation. `PARTIAL` can include usable data, malformed records or a cursor loop. `DENIED` requires access review. Only an explicit `SpaceNotFound` yields `MISSING_SPACE`, which can also conceal a private Space. Never create it automatically. Other failures such as timeouts and generic 404s give `UNAVAILABLE`.
- Use `hasMore` for `next()` and `canRetry` for `retry()`. A retry fetches failed author pages, plus fresh authorization, writer and moderation checks. A failed prerequisite is retried before resuming. Keep the latest page only. Empty or duplicate-only pages can have a valid continuation. Reopen to refresh content, discover new writers or recover from a loop.
- On logout or before replacing the OAuth session, call `session.close()`, cancel the screen scope and clear all app-held rows and pages, even for the same DID. Closing cancels reads, hides page data and disables continuations. Copies already held by the app remain its responsibility.

### Private friends and moderated groups

Run the [compiled examples](../android/src/test/kotlin/SharedFeeds.kt) with the [local tests](testing.md#shared-space-reads). `friendFeed` reads one consenting friend’s Space. `clubFeed` reads the group’s own account labels in `org.atgrp.members` and record labels in the content Space before each batch. It excludes active `!takedown` targets. If either list is incomplete or unavailable, the feed returns no records. See [Atmosphere Groups moderation](https://www.atmospheregroups.org/spec/#moderation).

For your own rules, supply a suspending `moderation` callback returning `SpaceFilter(blockedAuthors, hiddenUris)`. Throw when a required decision is unavailable. The reader skips blocked writers before resolving their hosts and excludes hidden record URIs from the snapshot. Without this callback the reader applies no app-specific moderation.

### Transport and limits

The SDK resolves hostname-level `did:web` via HTTPS and `did:plc` via plc.directory. It checks the [DID document](https://atproto.com/specs/did) identity, PDS service and allowed origin on each batch. A move to an untrusted host stops reads there until the app updates its configuration. The directory and hosts can observe lookups. Keep request URLs, headers and private JSON out of logs.

For paged reads, only `getDelegationToken` uses the signed personal transport. The authority receives that delegation in `authorizeSpaceSync`. A fresh P-256 key signs the Space credential and audience DID for `listWriters` and `listRecords`. The reader checks token bindings and expiry. Receiving servers verify JWT signatures. The list path trusts the resolved servers over HTTPS and does not perform cryptographic repo synchronization. Hosts requiring client attestation are unsupported. There is no public fallback, notification registration or application write.

Each action loads up to four author pages of up to 100 records each. Writer discovery runs to completion before selecting authors so removals on later pages apply. Both writer and per-author scans stop after 100 pages. Shared HTTP responses above 4,194,304 decoded characters fail as unavailable. The reader retains visible rows in memory. Access and moderation are rechecked on each action. There is no live revocation stream. Reopen on resume or after a reported change.
