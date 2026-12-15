# Swift · Read a runner's community on iOS

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Supports iOS 15+ and macOS 12+. In Xcode choose File → Add Package Dependencies, paste the repository URL and select 0.7.0. Or use a Swift package manifest.

```swift
.package(url: "https://github.com/aPeterHeise/vibemarket-sdk.git", exact: "0.7.0")
// In your target dependencies
.product(name: "VibeMarket", package: "vibemarket-sdk")
```

Alternatively unzip the [static XCFramework](https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/VibeMarket.xcframework.zip), add it to the app target and choose Do Not Embed. It contains arm64 iPhone and arm64 simulator slices. Use SwiftPM for other architectures. Choose one installation method.

## First read

```swift
import VibeMarket

func check(handle: String, appPassword: String) async throws -> Int {
    let sdk = try await Client.login(pds: Providers.vibe,
        identifier: handle, appPassword: appPassword)
    let page = try await sdk.memberships()
    return page.records.count
}
```

Pass a test app password at runtime for this public read. Never embed credentials. For production and private data, use an OAuth coordinator and bind its signed PDS requests. The closure is Sendable and must return Data for success or throw.

**Legacy migration only.** The following direct client uses the mixed Space. New apps should follow the [dedicated Vault example](privacy.md) for this language.

```swift
let sdk = try Client(did: sessionDid) { path, body in
    try await signedJSON(path, body)
}
// On first opt-in
try await sdk.createPrivateSpace()
_ = try await sdk.save(.run(meters: 5000, seconds: 1500, day: "2026-06-30"))
let page = try await sdk.activities(.running)
print(page.records.first?.value.distance ?? "No runs")
```

Expect 5000 metres. In SwiftUI, cancel view tasks on sign-out. Surface VibeError.http to the UI without logging payloads. For a group use `try await Client.createGroup(host: Providers.grain, authorize: authorize)`. Implement authorize with your OAuth coordinator as described in [provider setup](providers.md).

## Open a library

**Deprecated.** Use this section only to migrate existing mixed libraries. For new apps use [Vault](privacy.md) for full access to a dedicated Space or [managed transfers](features.md) for selected records.

After OAuth, keep each page with the current session. A button can use the continuation when `hasMore` is true.

```swift
let library = try await sdk.openLibrary(.running)
let first = library.activities
// On demand
let next = try await first.next()
```

Use `first.records` and `first.status` independently of the membership and contact results. Cancel outstanding tasks on sign-out.

See [page statuses and privacy](people.md#1-open-the-library) and [all nine schemas](schemas.md).

**Next** · [Find people, add friends and recover memberships](people.md).
