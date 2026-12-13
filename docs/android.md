# Kotlin · Add a club to an Android app

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Use Android API 26+ with Java 17 and Kotlin 2.2.20 or newer. Download [the Kotlin JAR](https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.5.1/vibemarket-0.5.1.jar) into app/libs. Android supplies org.json. The standalone Java JAR is for servers.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(files("libs/vibemarket-0.5.1.jar"))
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

## Open a library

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

Only `getDelegationToken` uses the signed personal transport. The authority receives that delegation in `authorizeSpaceSync`. A fresh P-256 key signs the Space credential and audience DID for `listWriters` and `listRecords`. The reader checks token bindings and expiry. Receiving servers verify JWT signatures. The list path trusts the resolved servers over HTTPS and does not perform cryptographic repo synchronization. Hosts requiring client attestation are unsupported. There is no public fallback, notification registration or application write.

Each action loads up to four author pages of up to 100 records each. Writer discovery runs to completion before selecting authors so removals on later pages apply. Both writer and per-author scans stop after 100 pages. Shared HTTP responses above 4,194,304 decoded characters fail as unavailable. The reader retains visible rows in memory. Access and moderation are rechecked on each action. There is no live revocation stream. Reopen on resume or after a reported change.
