# Choose an account provider and a group host

A runner might sign in through Eurosky and organize a club on Grain. Those are two separate accounts. Keep the person's DID and the group's DID in separate slots.

| Service | HTTPS origin | Purpose |
| --- | --- | --- |
| [Eurosky](https://portal.eurosky.tech/create-account) | https://eurosky.social | Account provider |
| [Bluesky](https://bsky.app) | https://bsky.social | Account provider |
| [Grain](https://groups.grain.social/xrpc/com.atproto.server.describeServer) | https://groups.grain.social | Group host |
| [Atmosynth](https://groups.atmosynth.at/xrpc/com.atproto.server.describeServer) | https://groups.atmosynth.at | Group host, invitation required when checked |
| [Self-hosted](https://github.com/bluesky-social/group-host) | Your own HTTPS origin | Group host |

These presets are starting points. For an existing identity prefer the user's handle so OAuth can follow their current PDS. Never send a token for one host to another. Check each host's terms, invite policy and app permissions before onboarding.

## Start a real Atmosphere Group

1. Run `npm run browser` from the SDK checkout. Before signing in, use **Check host**. Enter an HTTPS origin or choose a preset.
2. Click **Create group via OAuth**. The SDK sends `prompt=create` to the group host. Authenticate your personal account there, choose the group's identity and review the grants. The group host controls creation, including invitations. A successful callback is a **group** session.
3. Review the group's visibility and join policy in the host console. Public discovery, public board content and open admission are different settings. The SDK never changes the join policy implicitly.
4. Choose **Publish group declaration** for public discovery. Choose **Create public board** only for intentionally public content. This creates a separate Space using `org.atgrp.policy` with publicRead and writer grants for the default admin and member roles. Verify those role IDs on your host. A host may refuse a grant. Do not treat refusal as success.
5. Sign out of the group. Participants publish with their own account. The personal PDS stores their contribution. Do not use the group's token for a member.

```ts
import {groupHosts, groupScope, participationScope} from "vibemarket-sdk"
import {browserLogin} from "vibemarket-sdk/browser"

// On the group management screen
const auth = await browserLogin(groupScope)
if (!auth.sdk) {
  // Call on a user gesture
  await auth.createGroup(groupHosts.grain)
} else if (auth.state === "create-group") {
  // Show the group DID for confirmation, then offer separate actions
  const group = auth.sdk
  const declare = () => group.declareGroup()
  const makeBoard = () => group.createPublicBoard()
}
```

For a participant, request only the permissions your feature needs. Use a separate route and check the returned DID. Resolve the group DID's current PDS before calling requestJoin. Pass the corresponding origin from a trusted host list.

```ts
const write = "space:de.pheise.vibemarket.board?authority=*&collection=space.for-my.activity&action=create"
const member = await browserLogin(`atproto ${participationScope} ${write}`)
// After member sign-in and their request to join
const result = await member.sdk!.requestJoin(groupDid, groupHosts.grain)
if (result.status === "admitted") {
  // After explicit consent to share this run publicly
  await member.sdk!.publishToBoard(groupDid, {
    kind: "running", day: "2026-06-30", meters: 5000, seconds: 1500
  })
}
```

The browser helper proxies the request through the personal PDS and writes confirmation on admission. Pending requests require approval. If confirmation failed after admission, retry `confirmJoin(groupDid)`. This helper does not redeem invites. Other SDKs expose the group creation OAuth hook, declaration, board creation and public board write. Use your host's UI for admission there.

## OAuth adapters outside the browser

Implement the platform adapter once. Use an [AT Protocol OAuth client](https://atproto.com/guides/about-oauth) that handles discovery, state, PKCE, DPoP, nonce challenges and refresh. Your authorization callback receives the issuer, scope and prompt. Return the SDK client constructed with the **verified session DID** and its signed request function. For a null body issue GET, otherwise POST JSON. Resolve the relative path against the session's verified PDS origin. Preserve query parameters. Throw for non-success responses. Never log the body or authentication headers.

OAuth for a normal account starts with a handle or account provider. Add `atproto` and the private scope constant to read/write the personal library. Use explicit collections as shown in [browser.ts](../src/browser.ts). They allow testing without relying on DNS publication of these experimental Lexicons. Group creation uses its own scope. Include all planned scopes in production client metadata, and request only the relevant subset per session.

Checked the provider metadata and actual OAuth authorization pages in December 2026. No third-party account or group was created during release testing. Server policies may change. [Atmosphere Groups specification](https://www.atmospheregroups.org/spec/) · [Reference examples](https://github.com/bluesky-social/group-host/tree/main/examples) · [Spaces](https://atproto.com/guides/spaces-data)
