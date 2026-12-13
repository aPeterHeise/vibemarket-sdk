# Web · Sign in and find your clubs

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

**Goal** — show existing memberships after a user signs in. You need Node 24, a browser with WebCrypto and a test handle. Try the [playground](../examples/browser) first with `npm ci && npm run browser`. Use the printed 127.0.0.1 URL. A localhost redirect needs to return to the exact same browser origin.

## 1. Install in your app

```sh
npm install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.5.0/vibemarket-sdk-0.5.0.tgz @atproto/oauth-client-browser@0.6.0
```

This is ESM. The core works without the browser OAuth peer. Import the browser module only on the client. A bundler such as Vite resolves the package imports.

## 2. Add a login button and a list

```html
<button id="signin">Sign in with Vibe ID</button>
<button id="logout" hidden>Sign out</button>
<ul id="clubs"></ul>
```

Run the following in a browser module on page load, including the redirect back from your provider.

```js
import { providers } from "vibemarket-sdk"
import { browserLogin } from "vibemarket-sdk/browser"

const auth = await browserLogin("atproto")
const sdk = auth.sdk
const login = document.querySelector("#signin")
login.hidden = Boolean(sdk)
login.onclick = () => auth.signIn(providers.vibe)
if (sdk) {
  const logout = document.querySelector("#logout")
  logout.hidden = false
  logout.onclick = async () => { await auth.signOut(); location.reload() }
  let cursor
  do {
    const page = await sdk.memberships(cursor)
    for (const {value} of page.records) {
      const row = document.createElement("li")
      row.textContent = value.community
      document.querySelector("#clubs").append(row)
    }
    cursor = page.cursor
  } while (cursor)
}
```

An empty list is normal for a new identity. Pass a handle to `auth.signIn` for existing users. The optional third browserLogin parameter sets the handle resolver. It defaults to public.api.bsky.app.

## 3. Verify portability

Publish one test club and join it using the README snippet. Open a second app or a fresh browser profile, sign in with the same account and compare the community URI. Try another DID and check the first account's list is gone. For a separate private feature use the friend vault and a fresh scoped grant.

## 4. Ship on HTTPS

Serve OAuth metadata as application/json at an HTTPS URL under your own origin. Use the same URL as client_id and as the second argument to browserLogin. Replace the example URLs and set scope to the union of all scopes your app actually uses. This example is for public clubs only, so call browserLogin with `atproto ${clubScope}` and omit private UI.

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
  "scope":"atproto repo:de.pheise.vibemarket.community repo:de.pheise.vibemarket.membership"
}
```

Check [AT Protocol OAuth](https://atproto.com/guides/about-oauth) and [security notes](../SECURITY.md) before shipping. Dispose the client on teardown in a single-page app. Use a single instance per screen.

## Open a library

Legacy migration only. This requires a separate broad authorization to the whole personal library. The identity example above cannot read private records.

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
