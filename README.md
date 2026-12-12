<img align="right" width="31%" src="docs/community.webp" alt="The VibeMarket community in Munich">

# VibeMarket SDK

[![Build](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml/badge.svg)](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/aPeterHeise/vibemarket-sdk?color=ff4918)](https://github.com/aPeterHeise/vibemarket-sdk/releases)
[![MIT](https://img.shields.io/badge/license-MIT-171717)](LICENSE)

**New app. Same people.** Build a running club in one app and pick it up in another. People sign in again with their existing identity and decide what to share. Compatible apps read the same records from the user's Personal Data Server (PDS).

[Create an account with Vibe ID](docs/providers.md#invite-a-person-to-create-an-account) · [Download v0.1.1](https://github.com/aPeterHeise/vibemarket-sdk/releases/tag/v0.1.1) · [Copy the agent prompt](docs/ai-integration.md) · [Choose providers](docs/providers.md) · [App market](https://vibemarket.pheise.de)

Developer preview · MIT · No VibeMarket API key or hosting subscription required.

<br clear="right">

## Try it in two minutes

With Node 24, run this in a terminal. No account needed.

```sh
git clone https://github.com/aPeterHeise/vibemarket-sdk.git
cd vibemarket-sdk
npm ci
npm ci --prefix examples/switch
npm run demo
```

You should see a community URI followed by “Second session recovered club, private run and friend”. [The demo](examples/switch/demo.mjs) starts the reference PDS on loopback with a temporary account and a stub PLC identity directory. Two separately authenticated clients read the same repository. The test checks that a 5K is absent from public records until shared. The demo removes its temporary database when finished.

Want a real sign-in? Run `npm run browser`, open the printed **127.0.0.1** URL and select Eurosky, Bluesky or a handle. The [browser playground](examples/browser) also starts Atmosphere Group creation at a host you choose. This uses real accounts. Confirm only writes you want to make.

## Pick your stack

| Tutorial | Install from the release | Auth |
| --- | --- | --- |
| [TypeScript / JavaScript](docs/web.md) | npm tarball with types | Browser OAuth included via optional peer |
| [Kotlin / Android](docs/android.md) | Lightweight JAR + coroutines | Signed transport or app password |
| [Swift / iOS](docs/ios.md) | Swift Package Manager or arm64 XCFramework | Signed transport or app password |
| [Python](docs/python.md) | Wheel, no runtime dependencies | Signed transport or app password |
| [Java 17](docs/java.md) | Standalone JAR with CompletableFuture API | Signed transport or app password |

Use OAuth in user-facing apps. Outside the browser, bring your platform's OAuth session and connect its signed requests to the SDK. App passwords are for development with public data only. They cannot open Spaces. Never collect a user's main password.

## First integration

```sh
npm install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.1.1/vibemarket-sdk-0.1.1.tgz @atproto/oauth-client-browser@0.6.0
```

In a browser module on `http://127.0.0.1`, with a button named `login`:

```ts
import { providers } from "vibemarket-sdk"
import { browserLogin, clubScope, privateScope } from "vibemarket-sdk/browser"

const auth = await browserLogin(`atproto ${clubScope} ${privateScope}`)
const sdk = auth.sdk
if (!sdk) {
  document.getElementById("login")!.onclick = () => auth.signIn(providers.eurosky)
} else {
  console.log("My existing clubs", (await sdk.memberships()).records)
}
```

After sign-in, connect these actions to separate buttons. Publishing a club and joining one are public actions. A private save never falls back to the public repository.

```ts
// App A, after the organizer approves the listing
const club = await sdk.publishSpace("Isar Run Club", "running")
await sdk.join(club.uri)

// Once per account, when the user chooses to enable private storage
await sdk.createPrivateSpace()
await sdk.save({ kind: "running", day: "2026-06-30", meters: 5000, seconds: 1500 })

// App B, after a fresh sign-in and consent with the same DID
const clubs = await sdk.memberships()
const runs = await sdk.activities("running")
```

For a group with its **own DID, roles and group host**, use [Atmosphere Groups](docs/providers.md). The lightweight public club above is a pair of open records. It represents a voluntary affiliation and cannot enforce admission.

## What travels

- **Identity** uses the DID. A handle can change. People must consent in each app. The SDK cannot transfer existing email users or enroll people silently.
- **Friends** are a personal address book. Public follows use Bluesky's existing graph. Neither implies mutual acceptance.
- **Activities** use [six schemas](docs/schemas.md). Runs use the community's for-my.space beta. GPS, biometrics and exact start times are omitted. Dating profiles have no public helper.
- **Community** data can live in public repositories or an independent Atmosphere Group. Indexing all members, moderation operations, real-time aggregation and billing require separate infrastructure.

## Build with an agent

1. Open [the agent guide](docs/ai-integration.md), copy its fenced prompt and paste it into your project’s coding assistant.
2. Set the language, category and provider. Or [generate a tailored prompt](https://vibemarket.pheise.de/#developers).
3. Review the requested OAuth permissions. Test with two fresh app sessions before inviting a club.

[API guide & troubleshooting](docs/api.md) · [Testing and release process](docs/testing.md) · [Security notes](SECURITY.md)

Independent project. No affiliation with the named providers. AT Protocol Spaces and Atmosphere Groups are beta specifications. This release has no hosted VibeMarket backend.

## Help shape the next release

[Contribute](CONTRIBUTING.md) · [Request a feature](https://github.com/aPeterHeise/vibemarket-sdk/issues/new/choose) · [Changelog](CHANGELOG.md) · [Code of conduct](CODE_OF_CONDUCT.md)

A particularly useful contribution is a small example of two apps reading the same record. Share the provider, language and schema version, with synthetic data only.
