# Find a runner and bring a club into a second app

Imagine Mira installs your new running app. She already joined a club in the old one. Let her check what came across, find a teammate, and save that person privately. Each step works independently.

**Try it first** · Follow the [local demo instructions](../README.md#run-locally). The test signs in twice with the same DID, finds a club and a friend, retries both additions, and checks that there’s still only one of each. Use `npm run browser` with a test identity for the interactive version.

## 1. Open the library

**Migration only.** `openLibrary` and `privateScope` are deprecated. For new apps use a separate [Vault](privacy.md) per audience and request memberships independently. For a one-time import use [managed transfers](features.md). This older walkthrough needs the broad authorization described in the [web tutorial](web.md).

```ts
const library = await sdk.openLibrary("running")
let page = library.activities
// Display page.records with page.status, then call this on demand.
async function loadMore() {
  if (!page.next) return
  page = await page.next()
  return page
}
```

The SDK reads the first page of public memberships, private friends and private activities once each. It checks the personal Space policy before every private list read. The result includes the signed session's DID. Each list can succeed or fail independently. Opening the library never creates a Space or writes a record.

| Page status | What the app should do |
| --- | --- |
| ok | Append the returned records. Offer another page if a continuation exists. Show an empty state only when the list is complete and no rows were found. |
| partial | Keep usable rows. A cursor repeated or a row lacked an identity. Pagination stopped. Offer a refresh. |
| denied | The provider returned 401 or 403. Offer sign-in or a permissions review. |
| missingSpace | The provider explicitly reported SpaceNotFound for a private read. Ask the user before creating a personal Space, then reopen. |
| unavailable | Offer retry. Check network, provider support, adapter errors and the personal Space policy. |

Each continuation reads just its list and returns only new rows. Retain the latest page and append its records to the list. Disable repeated taps during a request. Keep earlier rows if a later page fails. An empty page may contain only duplicates and still have a continuation. Contacts use the subject DID, affiliations use the community URI and activities use the record key within the selected collection. Two runs can have identical measurements. The SDK keeps opaque cursors internal.

Discard records, pending results and continuations on sign-out or session change. Keep date formatting, rankings, local IDs and audience choices in the app. A signed transport should throw the platform's VibeError with the HTTP status and XRPC error code. A generic 404 does not establish that a Space is missing.

**Count-only checks** · `portability` still scans up to 100 pages per list and reports raw counts, including duplicates. A repeated cursor or page limit gives a partial count. Denied and unavailable counts are placeholders. This older API reports missing Spaces as unavailable. Skip this scan when you plan to display records.

See the platform examples for [Kotlin](android.md#open-a-library), [Java](java.md#open-a-library), [Swift](ios.md#open-a-library), [Python](python.md#open-a-library) and [TypeScript](web.md#open-a-library). For a server change, follow the [account migration guide](https://atproto.com/guides/account-migration) and verify private Spaces separately.

**Reading someone else’s contributions** · A contact or public membership grants no access. For an existing share, see the [Kotlin v0.4.0](android.md#read-a-shared-space). Its pages can lose rows after a permission or moderation change. Render the current snapshot instead of appending to an independent cache.

## 2. Search by name or resolve a handle

```ts
import { searchPeople, resolveHandle } from "vibemarket-sdk"

const page = await searchPeople("Mira")
const next = page.cursor ? await searchPeople("Mira", page.cursor) : undefined
// A second path for someone who knows the exact handle
const did = await resolveHandle("@bsky.app")
```

Render the display name and handle as untrusted text. Have the user select a result and confirm its DID. Never pick the first match automatically. Handles can change. Directory results come from the [Bluesky public AppView](https://docs.bsky.app/docs/api/app-bsky-actor-search-actors) by default. It indexes a subset of the network. A person with no indexed profile can still have a resolvable handle.

Search sends the query to the directory without the signed PDS transport. Explain this before sending input, keep your private address book local and avoid logging results. To use a compatible directory, pass its trusted HTTPS origin as the third search argument or second resolution argument. Each search requests 25 results. Pass the cursor unchanged and stop when it is absent.

## 3. Connect the buttons

The snippets assume a signed-in client named `sdk`, a selected `did` and a public club record URI named `clubUri`. Use a separate confirmation for each write. If the person has no personal Space yet, ask before calling `createPrivateSpace()` once. Never publish contacts as a fallback.

### TypeScript and JavaScript

```ts
const contact = await sdk.findFriend(did)
const affiliation = await sdk.findMembership(clubUri)

// Call from separate confirmation handlers
const savePrivately = () => sdk.addFriendOnce(did)
const joinPublicly = () => sdk.joinOnce(clubUri)
```

### Kotlin

```kotlin
// Inside a coroutine
val page = sdk.searchPeople("Mira").getJSONArray("actors")
val contact = sdk.findFriend(did)
val affiliation = sdk.findMembership(clubUri)
suspend fun savePrivately() = sdk.addFriendOnce(did)
suspend fun joinPublicly() = sdk.joinOnce(clubUri)
```

### Swift

```swift
let page = try await sdk.searchPeople("Mira")
let contact = try await sdk.findFriend(did)
let affiliation = try await sdk.findMembership(clubUri)
let savePrivately = { try await sdk.addFriendOnce(did) }
let joinPublicly = { try await sdk.joinOnce(clubUri) }
```

### Python

```python
page = sdk.search_people("Mira")
contact = sdk.find_friend(did)
affiliation = sdk.find_membership(club_uri)

def save_privately():
    return sdk.add_friend_once(did)

def join_publicly():
    return sdk.join_once(club_uri)
```

### Java 17

```java
// For a CLI or worker thread. Use thenCompose on the UI thread.
var page = sdk.searchPeople("Mira").join();
var contact = sdk.findFriend(did).join();
var affiliation = sdk.findMembership(clubUri).join();
Runnable savePrivately = () -> sdk.addFriendOnce(did).join();
Runnable joinPublicly = () -> sdk.joinOnce(clubUri).join();
```

The find methods return a matching record or null (Swift nil, Python None). An incomplete lookup raises an error. The two write helpers check existing pages, skip duplicates and return null when already present. They return a receipt for a new record. Concurrent devices can race between the check and the write. Disable repeated taps and reconcile duplicate records by DID or club URI.

## 4. Let the user change their mind

A private friend is a saved contact. A public follow is separate. A club membership is a public statement by the member. For moderated admission, use [Atmosphere Groups](providers.md#start-a-real-atmosphere-group).

To undo, pass the record key to `removeFriend(key)` or `leave(key)`. Use the saved record's rkey or the last segment of its URI. For membership use the member's record, never the club's own key. Refresh the list after deletion. Copies of previously public data can persist elsewhere.
