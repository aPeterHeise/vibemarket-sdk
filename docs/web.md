# Web · Sign in and find your clubs

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

**Goal** — show existing memberships after a user signs in. You need Node 24, a browser with WebCrypto and a test handle. Try the [playground](../examples/browser) first with `npm ci && npm run browser`. Use the printed 127.0.0.1 URL. A localhost redirect needs to return to the exact same browser origin.

## 1. Install in your app

```sh
npm install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/vibemarket-sdk-0.7.0.tgz @atproto/oauth-client-browser@0.6.0
```

This is ESM. The core works without the browser OAuth peer. Import the browser module only on the client. For a fresh project follow the [Vite setup](../README.md#quickstart) and use the two files below in place of the running example.

## 2. Add a login button and a list

Save as `index.html`.

```html
<!doctype html>
<title>My clubs</title>
<button id="signin" hidden>Sign in with Vibe ID</button>
<button id="logout" hidden>Sign out</button>
<button id="retry" hidden>Retry</button>
<p id="status" role="status">Opening…</p>
<ul id="clubs"></ul>
<script type="module" src="./main.js"></script>
```

Save as `main.js`. Run `npx vite --host 127.0.0.1` and use the printed URL, including on the redirect back from your provider.

```js
import { providers } from "vibemarket-sdk"
import { browserLogin } from "vibemarket-sdk/browser"

const login = document.querySelector("#signin")
const retry = document.querySelector("#retry")
const status = document.querySelector("#status")
const clubs = document.querySelector("#clubs")
let active = true
retry.onclick = () => location.reload()
try {
  const auth = await browserLogin("atproto")
  const sdk = auth.sdk
  login.hidden = Boolean(sdk)
  login.onclick = async () => {
    try { await auth.signIn(providers.vibe) }
    catch { status.textContent = "Sign-in failed. Try again." }
  }
  const logout = document.querySelector("#logout")
  logout.hidden = !sdk
  logout.onclick = async () => {
    active = false
    clubs.replaceChildren()
    status.textContent = "Signing out…"
    try { await auth.signOut() } finally { location.reload() }
  }
  status.textContent = sdk ? "Loading clubs…" : ""
  const seen = new Set()
  let cursor
  while (sdk) {
    const page = await sdk.memberships(cursor)
    if (!active) break
    for (const {value} of page.records) {
      if (typeof value.community !== "string") continue
      const row = document.createElement("li")
      row.textContent = value.community
      clubs.append(row)
    }
    cursor = page.cursor
    if (!cursor) {
      status.textContent = clubs.childElementCount ? "" : "No clubs yet."
      break
    }
    if (seen.has(cursor)) throw new Error("Repeated cursor")
    seen.add(cursor)
  }
} catch (error) {
  if (active) {
    status.textContent = [401, 403].includes(error.status)
      ? "Access denied. Check your sign-in."
      : "Could not finish loading clubs."
    retry.hidden = false
  }
}
```

An empty list is normal for a new identity. Pass a handle to `auth.signIn` for existing users. The optional third browserLogin parameter sets the handle resolver. It defaults to public.api.bsky.app.

## 3. Verify portability

Run the [local demo](../README.md#run-locally) to create and join a synthetic club without public writes. In the browser, use an account with an existing public membership. Open a fresh browser profile, sign in with the same account and compare the community URI. Try another DID and check the first account's list is gone.

## 4. Ship on HTTPS

Serve OAuth metadata as application/json at an HTTPS URL under your own origin. Replace the example URLs and call `browserLogin("atproto", "https://example.org/client-metadata.json")` with your own client ID. The public membership reader needs only identity. For other features include their scopes in metadata and request them separately at sign-in.

```json
{
  "client_id":"https://example.org/client-metadata.json",
  "client_name":"Isar Run Club",
  "application_type":"web",
  "redirect_uris":["https://example.org/"],
  "grant_types":["authorization_code","refresh_token"],
  "response_types":["code"],
  "token_endpoint_auth_method":"none",
  "dpop_bound_access_tokens":true,
  "scope":"atproto"
}
```

Check [AT Protocol OAuth](https://atproto.com/guides/about-oauth) and [security notes](../SECURITY.md) before shipping. Dispose the client on teardown in a single-page app. Use a single instance per screen.

## Open a library

**Deprecated.** Use this section only to migrate existing mixed libraries. For new apps use [Vault](privacy.md) for full access to a dedicated Space or [managed transfers](features.md) for selected records.

Legacy migration only. This requires a separate broad authorization to the whole personal library. Import `privateScope` from `vibemarket-sdk/browser` and request `browserLogin("atproto " + privateScope)` on a separate route. Use the signed-in `sdk` from that session below. The identity example above cannot read private records.

```ts
const library = await sdk.openLibrary("running")
let runs = library.activities
async function moreRuns() {
  const page = await runs.next?.()
  if (!page) return
  runs = page
  return page
}
```

Display the first records immediately. A later button click can call `moreRuns()` to get only the new rows and the latest status.

See [page statuses and privacy](people.md#1-open-the-library) and [all nine schemas](schemas.md).

**Next** · [Find people, add friends and recover memberships](people.md).
