# Java · Use the SDK from a JVM service

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Use Java 17+. Download [vibemarket-java-0.7.0.jar](https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/vibemarket-java-0.7.0.jar) into the working directory. This standalone JAR includes the Kotlin engine, standard library, coroutines and org.json. Do not also add the Android JAR.

Save as Check.java and run `java -cp vibemarket-java-0.7.0.jar Check.java` in a terminal. Use a test app password for this public read.

```java
import de.pheise.vibemarket.*;

class Check {
    public static void main(String[] args) {
        var console = System.console();
        var handle = console.readLine("Test handle: ");
        var secret = new String(console.readPassword("App password: "));
        try (var sdk = SocialClient.login(Providers.VIBE, handle, secret).join()) {
            var clubs = sdk.memberships().join().getJSONArray("records");
            System.out.println(clubs.length() + " clubs on this page");
        }
    }
}
```

For production inject a per-user OAuth session. Implement SignedRequest with a function taking the relative path and nullable JSONObject body and returning CompletableFuture&lt;JSONObject&gt;. Complete exceptionally for HTTP failures. Do not block your event loop.

**Legacy migration only.** The following direct client uses the mixed Space. New apps should follow the [dedicated Vault example](privacy.md) for this language.

```java
var sdk = new SocialClient(sessionDid, this::signedJson);
var run = new Activity.Run(5000, 1500, java.time.LocalDate.parse("2026-06-30"));
// After the user has enabled their Space with sdk.createPrivateSpace()
sdk.save(run)
   .thenCompose(saved -> sdk.activities(Category.RUNNING))
   .thenAccept(page -> System.out.println(page.getJSONArray("records").length()));
```

Close the client after outstanding operations finish. For Atmosphere Group creation, use `SocialClient.createGroup(Providers.GRAIN, this::authorize)` with a callback returning a future of the signed group client. See [provider setup](providers.md).

## Open a library

**Deprecated.** Use this section only to migrate existing mixed libraries. For new apps use [Vault](privacy.md) for full access to a dedicated Space or [managed transfers](features.md) for selected records.

With the OAuth client open, use the future returned by the library directly. Keep each page until the user asks for more.

```java
var library = sdk.openLibrary(Category.RUNNING);
var first = library.thenApply(SocialLibrary::getActivities);
// On demand, after checking page.getHasMore()
var next = first.thenCompose(SocialPage::next);
```

Read `page.getStatus()` and `page.getRecords()` for each result. A terminal page returns a future containing null from `next()`. Close the client at sign-out.

See [page statuses and privacy](people.md#1-open-the-library) and [all nine schemas](schemas.md).

**Next** · [Find people, add friends and recover memberships](people.md).
