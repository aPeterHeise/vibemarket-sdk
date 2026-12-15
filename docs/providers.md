# Choose an account provider and a group host

We recommend [Vibe ID](https://vibemarket.pheise.de/account) for new users. A runner might sign in through Vibe ID and organize a club on Grain. Those are two separate accounts. Keep the person's DID and the group's DID in separate slots.

| Service | HTTPS origin | Purpose |
| --- | --- | --- |
| [Vibe ID](https://vibemarket.pheise.de/account) | https://id.vibemarket.pheise.de | Recommended · Frankfurt pilot |
| [Eurosky](https://portal.eurosky.tech/create-account) | https://eurosky.social | Account provider |
| [Bluesky](https://bsky.app) | https://bsky.social | Account provider |
| [Grain](https://groups.grain.social/xrpc/com.atproto.server.describeServer) | https://groups.grain.social | Group host |
| [Atmosynth](https://groups.atmosynth.at/xrpc/com.atproto.server.describeServer) | https://groups.atmosynth.at | Group host, invitation required when checked |
| [Self-hosted](https://github.com/bluesky-social/group-host) | Your own HTTPS origin | Group host |

These presets are starting points. For an existing identity prefer the user's handle so OAuth can follow their current PDS. Never send a token for one host to another. Check each host's terms, invite policy and app permissions before onboarding.

## Create a Vibe ID

Link **Create a Vibe ID** to [the VibeMarket signup page](https://vibemarket.pheise.de/account). A new user verifies their Google email, chooses a username and sets a separate password on the PDS using the same email. Complete signup in the same browser within 15 minutes. Return to the app and sign in through OAuth. Your app never handles Google tokens or the account password.

The pilot currently supports 100 accounts. DNS activation for each new handle is manual. While it is pending, sign in with the provider origin. Email recovery is unavailable, so keep the password safe.

| Provider | TypeScript preset | Kotlin and Java | Swift | Python |
| --- | --- | --- | --- | --- |
| **Vibe ID** | `providers.vibe` | `Providers.VIBE` | `Providers.vibe` | `VIBE` |
| Eurosky | `providers.eurosky` | `Providers.EUROSKY` | `Providers.eurosky` | `EUROSKY` |
| Bluesky | `providers.bluesky` | `Providers.BLUESKY` | `Providers.bluesky` | `BLUESKY` |

For this example add `<a id="signup">Create a Vibe ID</a>`, `<button id="signin">Sign in</button>` and `<output id="identity"></output>` before the module script.

```ts
import { providers } from "vibemarket-sdk"
import { browserLogin } from "vibemarket-sdk/browser"

const auth = await browserLogin("atproto") // local development on 127.0.0.1
if (!auth.sdk) {
  document.querySelector<HTMLAnchorElement>("#signup")!.href = "https://vibemarket.pheise.de/account"
  document.querySelector<HTMLButtonElement>("#signin")!.onclick = () => auth.signIn(providers.vibe)
} else {
  // OAuth returns a verified session. Use its DID as your account key.
  document.querySelector("#identity")!.textContent = auth.sdk.did
}
```

For production pass your HTTPS client metadata URL as the second argument. Identity alone grants no permission to edit records. Request additional scopes when a feature needs them. Use a provider origin for creation and a handle for returning users who may have migrated.

## Provider-native creation

For providers that support direct account creation use `auth.createAccount(provider)`. For Vibe ID use the signup link above so the same browser completes Google verification first. A bare OAuth create prompt cannot verify a Google email.

Use your platform OAuth adapter as described below. Each call passes the HTTPS issuer, requested scope and `create` prompt to that adapter. It must complete OAuth before returning the client.

| Language | Create with the identity scope |
| --- | --- |
| Kotlin | `Providers.createAccount(Providers.EUROSKY, authorize = ::authorize)` |
| Swift | `try await Client.createAccount(host: Providers.eurosky, authorize: authorize)` |
| Python | `vibemarket.create_account(vibemarket.EUROSKY, authorize)` |
| Java | `SocialClient.createAccount(Providers.EUROSKY, "atproto", this::authorize)` |

## Start a real Atmosphere Group

1. Run `npm run browser` from the SDK checkout. Before signing in, use **Check host**. Enter an HTTPS origin or choose a preset.
2. Click **Create group via OAuth**. The SDK sends `prompt=create` to the group host. Authenticate your personal account there, choose the group's identity and review the grants. The group host controls creation, including invitations. A successful callback is a **group** session.
3. Review the group's visibility and join policy in the host console. Public discovery, public board content and open admission are different settings. The SDK never changes the join policy implicitly.
4. Choose **Publish group declaration** for public discovery. Choose **Create public board** only for intentionally public content. This creates a separate Space using `org.atgrp.policy` with publicRead and writer grants for the default admin and member roles. Verify those role IDs on your host. A host may refuse a grant. Do not treat refusal as success.
5. Sign out of the group. Participants publish with their own account. The personal PDS stores their contribution. Do not use the group's token for a member.

```ts
import {groupHosts, groupScope} from "vibemarket-sdk"
import {browserLogin} from "vibemarket-sdk/browser"

// On the group management screen
const auth = await browserLogin(groupScope)
if (!auth.sdk) {
  // Add a button with id="create" to the management screen.
  document.querySelector<HTMLButtonElement>("#create")!.onclick =
    () => auth.createGroup(groupHosts.grain)
} else if (auth.state === "create-group") {
  // Show the group DID for confirmation, then offer separate actions
  const group = auth.sdk
  const declare = () => group.declareGroup()
  const makeBoard = () => group.createPublicBoard()
}
```

For a participant, request only the permissions your feature needs. Use a separate route and check the returned DID. Resolve the group DID's current PDS before calling requestJoin. Pass the corresponding origin from a trusted host list.

```ts
import {groupHosts, participationScope} from "vibemarket-sdk"
import {browserLogin} from "vibemarket-sdk/browser"

const write = "space:de.pheise.vibemarket.board?authority=*&collection=space.for-my.activity&action=create"
const member = await browserLogin(`atproto ${participationScope} ${write}`)

// Call after member sign-in and their request to join a verified Grain group.
async function joinGroup(groupDid: string) {
  const sdk = member.sdk
  if (!sdk) throw new Error("Sign in first")
  const result = await sdk.requestJoin(groupDid, groupHosts.grain)
  if (result.status !== "admitted") return
  // Offer this separate action only after explicit consent to share the run publicly.
  return () => sdk.publishToBoard(groupDid, {
    kind: "running", day: "2026-06-30", meters: 5000, seconds: 1500
  })
}
```

The browser helper proxies the request through the personal PDS and writes confirmation on admission. Pending requests require approval. If confirmation failed after admission, retry `confirmJoin(groupDid)`. This helper does not redeem invites. Kotlin 0.6.0 supports [anonymous profiles](android.md#public-group-profiles) and [personal participation](android.md#group-participation) with separate confirmation. The other native and server SDKs expose the group creation OAuth hook, declaration, board creation and public board write. Use your host's UI for admission there.

## Read an existing shared Space

Use the participant’s personal OAuth session. For an existing board keyed `self`, request a read grant matching the authority DID, type and key. Replace these synthetic values. Include the scopes in the HTTPS client metadata and request only those needed for the screen.

```text
atproto space:org.example.board?authority=did:web:group.example.com&skey=self&action=read
```

The [moderated Kotlin example](android.md#read-a-shared-space) also needs `space:org.atgrp.members?authority=did:web:group.example.com&skey=self&action=read` for account labels. The group host still decides whether to grant access. No group login, admission, write, management or new Space is required for these reads.

**Explain the actual access before sign-in.** Under the [Spaces permission model](https://github.com/bluesky-social/proposals/tree/main/0016-permissioned-data#oauth-scopes), `read` covers the whole Space and allows delegation. `read_self` covers only the account’s own repo there and cannot obtain a delegation token. Both ignore `collection` for reads. A filter limits what an app requests or displays. Use separate Spaces to enforce different read audiences.

## OAuth adapters outside the browser

Implement the platform adapter once. Use an [AT Protocol OAuth client](https://atproto.com/guides/about-oauth) that handles discovery, state, PKCE, DPoP, nonce challenges and refresh. Your authorization callback receives the issuer, scope and prompt. Return the SDK client constructed with the **verified session DID** and its signed request function. For a null body issue GET, otherwise POST JSON. Resolve the relative path against the session's verified PDS origin. Preserve query parameters. Throw for non-success responses. Never log the body or authentication headers.

OAuth for a normal account starts with a handle or account provider. For new private integrations use [Vault](privacy.md) with one feature grant. The older private scope constant opens the whole mixed library. Use explicit collections as shown in [browser.ts](../src/browser.ts). They allow testing without relying on DNS publication of these experimental Lexicons. Group creation uses its own scope. Include all planned scopes in production client metadata, and request only the relevant subset per session.

Checked the provider metadata and actual OAuth authorization pages in December 2026. No third-party account or group was created during release testing. Server policies may change. [Atmosphere Groups specification](https://www.atmospheregroups.org/spec/) · [Reference examples](https://github.com/bluesky-social/group-host/tree/main/examples) · [Spaces](https://atproto.com/guides/spaces-data)
