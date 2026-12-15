# VibeMarket SDK

[![Build](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml/badge.svg)](https://github.com/aPeterHeise/vibemarket-sdk/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/aPeterHeise/vibemarket-sdk?color=ff4918)](https://github.com/aPeterHeise/vibemarket-sdk/releases)
[![MIT](https://img.shields.io/badge/license-MIT-171717)](LICENSE)

**An AT Protocol wrapper for portable app data, Atmosphere Groups and privacy controls.** Use the same identity and record formats across TypeScript, Kotlin, Swift, Java and Python. Connect an existing OAuth session or start in a browser. No VibeMarket API key required.

[Quickstart](#quickstart) · [Privacy and consent](docs/privacy.md) · [Release packages and SHA256SUMS](https://github.com/aPeterHeise/vibemarket-sdk/releases/tag/v0.7.0) · [API](docs/api.md) · [Agent prompt](docs/ai-integration.md)

## What you can ship

| Need | Use | Boundary |
| --- | --- | --- |
| Sign in across apps | Browser OAuth or a verified signed transport | A stable DID identifies an account. No automatic account linking. |
| Bring back saved runs, listings or lessons | **Vault**, one personal Space per data type | Required review before each operation and a matching OAuth grant. |
| Import selected records | [Managed transfers preview](docs/features.md) | Requires an enabled provider and a registered recipient. |
| Save a contact | Friend vault | A private bookmark gives neither person access to the other's records. |
| Show a group before sign-in | [Kotlin group profiles](docs/android.md#public-group-profiles) | Requires public metadata and the configured host. |
| Create a community | [Atmosphere Groups](docs/providers.md) with a separate host and DID | Admission, public discovery and board access are separate. |
| Publish an item | A separate publish grant with an exact preview | Public records can be copied. Dating and contacts stay private in Vault. |

## Quickstart

To try the SDK without an account, [run the local demo](#run-locally). To read an existing running vault in a browser, use Node 24 and a test account on a provider that supports Spaces. Check the [release checksums](docs/testing.md), then start in an empty directory.

```sh
npm init -y
npm install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/vibemarket-sdk-0.7.0.tgz @atproto/oauth-client-browser@0.6.0
npm install -D vite
```

The browser OAuth dependency currently triggers an [npm audit warning for Zod](SECURITY.md). Review it before deploying.

Save this as `index.html`.

```html
<!doctype html>
<title>Saved runs</title>
<button id="running" disabled>Open saved runs</button>
<button id="logout" hidden>Sign out</button>
<p id="status" role="status"></p>
<script type="module" src="./main.ts"></script>
```

Save this as `main.ts` alongside it.

```ts
import { browserLogin } from "vibemarket-sdk/browser"
import { providers, vaultScope, VibeError } from "vibemarket-sdk"

const button = document.querySelector<HTMLButtonElement>("#running")!
const logout = document.querySelector<HTMLButtonElement>("#logout")!
const status = document.querySelector("#status")!
try {
  const auth = await browserLogin(vaultScope("running", "read"))
  button.disabled = false
  if (!auth.sdk) button.textContent = "Sign in with Vibe ID to read saved runs"
  logout.hidden = !auth.sdk
  logout.onclick = async () => {
    button.disabled = logout.disabled = true
    status.textContent = ""
    try { await auth.signOut() } finally { location.reload() }
  }
  button.onclick = async () => {
    button.disabled = logout.disabled = true
    status.textContent = "Opening…"
    try {
      if (!auth.sdk) return await auth.signIn(providers.vibe)
      const runs = await auth.vault({
        kind: "running", access: "read",
        operator: "Isar Pace", purpose: "Show my saved runs",
        review: async r => window.confirm(
          [r.operator, r.purpose, r.did, r.destination, r.preview].join("\n")
        ),
      })
      try {
        const { records } = await runs.list()
        status.textContent = records.length === 1
          ? "1 run on this page" : records.length + " runs on this page"
      } finally { runs.close() }
    } catch (error) {
      const code = error instanceof VibeError ? error.code : ""
      status.textContent = code === "Declined" ? "Cancelled."
        : code === "SpaceNotFound" ? "No running vault found."
        : code === "ScopeMismatch" ? "Sign out and grant access to the running vault."
        : "Could not open saved runs. Check access and try again."
    } finally { button.disabled = logout.disabled = false }
  }
} catch {
  status.textContent = "Sign-in failed. Reload to try again."
}
```

Run `npx vite --host 127.0.0.1` and open the printed URL. Sign in, then click **Open saved runs** to review access and count the first page. For an account without a vault, try the [public membership example](docs/web.md). Use [HTTPS client metadata](docs/web.md#4-ship-on-https) in production.

Implement an accessible review sheet and pagination using the [privacy guide](docs/privacy.md). Only offer creation with a separate edit grant on explicit request. An app receives the entire authorized Space. Use a source-side export for a subset.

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

Vault requires the app to supply a decision handler, checks the session grant, checks the personal policy and stops on refusal. The PDS enforces its OAuth scopes. A developer controls their own code. The SDK cannot certify that a dialog was truthful or delete downstream copies. The [managed transfer preview](docs/features.md) adds selective imports, withdrawal and deletion requests for registered Vibe ID clients. It requires the updated provider and dashboard. See the [control matrix](docs/privacy.md).

## Run locally

```sh
npm ci
npm test
npm ci --prefix examples/switch
npm run demo
```

The local demo uses synthetic accounts and a loopback PDS. It demonstrates the older mixed library. For a new integration start with Vault. The mixed-library methods and scope are deprecated and remain available for migration. They require separate privacy review and do not inherit Vault checks.

## Build with an agent

1. Open [the agent guide](docs/ai-integration.md), copy its fenced prompt and paste it into your project’s coding assistant.
2. Set the language, category and provider. Or [generate a tailored prompt](https://vibemarket.pheise.de/#developers).
3. Review the requested OAuth permissions. Test with two fresh app sessions before inviting a club.

[API guide & troubleshooting](docs/api.md) · [Testing and release process](docs/testing.md) · [Security notes](SECURITY.md)

Independent project. No affiliation with the named providers. AT Protocol Spaces and Atmosphere Groups are beta specifications. The SDK runs independently of the optional Vibe ID service.

## Help shape the next release

[Contribute](CONTRIBUTING.md) · [Request a feature](https://github.com/aPeterHeise/vibemarket-sdk/issues/new/choose) · [Changelog](CHANGELOG.md) · [Code of conduct](CODE_OF_CONDUCT.md)

A particularly useful contribution is a small example of two apps reading the same record. Share the provider, language and schema version, with synthetic data only.
