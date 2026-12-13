# VibeMarket SDK

[![Build](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml/badge.svg)](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/aPeterHeise/vibemarket-sdk?color=ff4918)](https://github.com/aPeterHeise/vibemarket-sdk/releases)
[![MIT](https://img.shields.io/badge/license-MIT-171717)](LICENSE)

**An AT Protocol wrapper for portable app data, Atmosphere Groups and privacy controls.** Use the same identity and record formats across TypeScript, Kotlin, Swift, Java and Python. Connect an existing OAuth session or start in a browser. No VibeMarket API key required.

[Quickstart](#quickstart) · [Privacy and consent](docs/privacy.md) · [Release packages and SHA256SUMS](https://github.com/aPeterHeise/vibemarket-sdk/releases/tag/v0.6.0) · [API](docs/api.md) · [Agent prompt](docs/ai-integration.md)

## What you can ship

| Need | Use | Boundary |
| --- | --- | --- |
| Sign in across apps | Browser OAuth or a verified signed transport | A stable DID identifies an account. No automatic account linking. |
| Bring back saved songs, listings or lessons | **Vault** in v0.5, one personal Space per data type | Required review before each operation and a matching OAuth grant. |
| Save a contact | Friend vault | A private bookmark gives neither person access to the other's records. |
| Show a group before sign-in | [Kotlin group profiles](docs/android.md#public-group-profiles) | Requires public metadata and the configured host. |
| Create a community | [Atmosphere Groups](docs/providers.md) with a separate host and DID | Admission, public discovery and board access are separate. |
| Publish an item | A separate publish grant with an exact preview | Public records can be copied. Dating and contacts stay private in Vault. |

## Quickstart

Install the [release](https://github.com/aPeterHeise/vibemarket-sdk/releases/tag/v0.6.0) and check its SHA256SUMS. For a browser app use an HTTPS client metadata document or develop on 127.0.0.1.

```sh
npm install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.6.0/vibemarket-sdk-0.6.0.tgz @atproto/oauth-client-browser@0.6.0
```

```ts
import { browserLogin } from "vibemarket-sdk/browser"
import { vaultScope } from "vibemarket-sdk"

// On a dedicated "Open saved music" route. For identity alone use "atproto".
const auth = await browserLogin(vaultScope("music", "read"))
const button = document.querySelector<HTMLButtonElement>("#music")!
button.onclick = async () => {
  if (!auth.sdk) return auth.signIn("https://id.vibemarket.pheise.de")
  const songs = await auth.vault({
    kind: "music", access: "read",
    operator: "Example Music", purpose: "Show my saved music",
    review: async r => window.confirm(
      [r.operator, r.purpose, r.did, r.destination, r.preview].join("\n")
    ),
  })
  try {
    const page = await songs.list()
    button.textContent = page.records.length + " songs on this page"
  } finally { songs.close() }
}
```

This example reads an existing music vault. Implement a real accessible review sheet and handle denial, missing Spaces and pagination using the [privacy guide](docs/privacy.md). Only offer creation with a separate edit grant on explicit request. An app receives the entire authorized Space. Use a source-side export for a subset.

## Pick your stack

| Tutorial | Install from the release | Auth |
| --- | --- | --- |
| [TypeScript / JavaScript](docs/web.md) | npm tarball with types | Browser OAuth included via optional peer |
| [Kotlin / Android](docs/android.md) | Lightweight JAR + coroutines | Signed transport or app password |
| [Swift / iOS](docs/ios.md) | Swift Package Manager or arm64 XCFramework | Signed transport or app password |
| [Python](docs/python.md) | Wheel, no runtime dependencies | Signed transport or app password |
| [Java 17](docs/java.md) | Standalone JAR with CompletableFuture API | Signed transport or app password |

Use OAuth in user-facing apps. Outside the browser, bring your platform's OAuth session and connect its signed requests to the SDK. App passwords are for development with public data only. They cannot open Spaces. Never collect a user's main password.

[Account providers](docs/providers.md) · [Nine activity schemas](docs/schemas.md) · [Read a shared Space in Kotlin](docs/android.md#read-a-shared-space) · [Public communities and legacy contacts](docs/people.md)

## Compliance support

Vault requires the app to supply a decision handler, checks the session grant, checks the personal policy and stops on refusal. The PDS enforces its OAuth scopes. A developer controls their own code. The SDK cannot certify that a dialog was truthful or delete downstream copies. Hosted receipts, cross-app revocation and legal workflows are proposed services. See the [control matrix](docs/privacy.md).

## Run locally

```sh
npm ci
npm test
npm ci --prefix examples/switch
npm run demo
```

The local demo uses synthetic accounts and a loopback PDS. It demonstrates the older mixed library. For a new integration start with Vault. Existing raw clients and the mixed library remain compatible. They require separate privacy review and do not inherit Vault checks.

## Build with an agent

1. Open [the agent guide](docs/ai-integration.md), copy its fenced prompt and paste it into your project’s coding assistant.
2. Set the language, category and provider. Or [generate a tailored prompt](https://vibemarket.pheise.de/#developers).
3. Review the requested OAuth permissions. Test with two fresh app sessions before inviting a club.

[API guide & troubleshooting](docs/api.md) · [Testing and release process](docs/testing.md) · [Security notes](SECURITY.md)

Independent project. No affiliation with the named providers. AT Protocol Spaces and Atmosphere Groups are beta specifications. The SDK runs independently of the optional Vibe ID service.

## Help shape the next release

[Contribute](CONTRIBUTING.md) · [Request a feature](https://github.com/aPeterHeise/vibemarket-sdk/issues/new/choose) · [Changelog](CHANGELOG.md) · [Code of conduct](CODE_OF_CONDUCT.md)

A particularly useful contribution is a small example of two apps reading the same record. Share the provider, language and schema version, with synthetic data only.
