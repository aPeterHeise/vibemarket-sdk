# Find a runner and bring a club into a second app

Imagine Mira installs your new running app. She already joined a club in the old one. Let her check what came across, find a teammate, and save that person privately. Each step works independently.

**Try it first** · Run `npm run demo` after the [two-minute setup](../README.md#try-it-in-two-minutes). The test signs in twice with the same DID, finds a club and a friend, retries both additions, and checks that there’s still only one of each. Use `npm run browser` with a test identity for the interactive version.

## 1. Check what the new app can read

Sign in with [Vibe ID or an existing provider](providers.md). Request only the permissions you use. For this walkthrough, use the personal Space and club scopes in the [browser tutorial](web.md), or their equivalents on your platform. Keep each person's data under the DID returned by OAuth. Clear the previous user's data on sign-out.

```ts
const report = await sdk.portability("running")
if (report.friends.status === "ok") {
  const page = await sdk.friends()
  // Render page.records. For the next page, pass page.cursor to friends().
}
```

The check is read-only. It returns the signed-in DID plus a separate status and count for private `friends`, public `memberships`, and private `activities` in the selected schema. Check the status before displaying a number.

| Status | What the app should do |
| --- | --- |
| ok | Show the count. Zero means the read completed and returned no records. |
| partial | Offer manual pagination. The helper stopped at 100 pages or a repeated cursor. The count covers pages read and may contain duplicates. |
| denied | The provider returned 401 or 403. Offer sign-in or a permissions review. Ignore the count. |
| unavailable | Ignore the count. Check network, Space setup, provider support and adapter errors. |

A platform adapter must preserve HTTP errors as the SDK's VibeError for permission detection. Opening a library in another app needs compatible schemas, an existing Space and the user's consent. This check neither copies records nor migrates a PDS. For a server change, follow the [account migration guide](https://atproto.com/guides/account-migration) and verify private Spaces separately.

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
val report = sdk.portability(Category.RUNNING)
suspend fun savePrivately() = sdk.addFriendOnce(did)
suspend fun joinPublicly() = sdk.joinOnce(clubUri)
```

### Swift

```swift
let page = try await sdk.searchPeople("Mira")
let contact = try await sdk.findFriend(did)
let affiliation = try await sdk.findMembership(clubUri)
let report = try await sdk.portability(.running)
let savePrivately = { try await sdk.addFriendOnce(did) }
let joinPublicly = { try await sdk.joinOnce(clubUri) }
```

### Python

```python
page = sdk.search_people("Mira")
contact = sdk.find_friend(did)
affiliation = sdk.find_membership(club_uri)
report = sdk.portability("running")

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
var report = sdk.portability(Category.RUNNING).join();
Runnable savePrivately = () -> sdk.addFriendOnce(did).join();
Runnable joinPublicly = () -> sdk.joinOnce(clubUri).join();
```

The find methods return a matching record or null (Swift nil, Python None). An incomplete lookup raises an error. The two write helpers check existing pages, skip duplicates and return null when already present. They return a receipt for a new record. Concurrent devices can race between the check and the write. Disable repeated taps and reconcile duplicate records by DID or club URI.

## 4. Let the user change their mind

A private friend is a saved contact. A public follow is separate. A club membership is a public statement by the member. For moderated admission, use [Atmosphere Groups](providers.md#start-a-real-atmosphere-group).

To undo, pass the record key to `removeFriend(key)` or `leave(key)`. Use the saved record's rkey or the last segment of its URI. For membership use the member's record, never the club's own key. Refresh the list after deletion. Copies of previously public data can persist elsewhere.
