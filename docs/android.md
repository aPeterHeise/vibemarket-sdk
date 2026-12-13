# Kotlin · Add a club to an Android app

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Use Android API 26+ with Java 17 and Kotlin 2.2.20 or newer. Download [the Kotlin JAR](https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.3.0/vibemarket-0.3.0.jar) into app/libs. Android supplies org.json. The standalone Java JAR is for servers.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(files("libs/vibemarket-0.3.0.jar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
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

For a separate group account, call `Providers.createGroup(Providers.GRAIN, ::authorize)`. Your suspending authorize function takes issuer, scope and prompt strings and returns a group-bound VibeMarket. See [provider setup](providers.md) for permissions and consent. For a plain Kotlin JVM project also include org.json:json:20250517.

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
