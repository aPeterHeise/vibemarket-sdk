# Managed transfers · SDK preview

Use a [Vault](privacy.md) if the app needs every record in a dedicated Space. For a one-time import, use a registered feature. SDK v0.7.0 includes the client API. Transfers require an enabled provider, a matching dashboard and a registered recipient. This is a pilot. If unavailable, stop the import without requesting broader access.

## Import selected runs

1. Register a dedicated HTTPS OAuth client with the Vibe ID operator. Agree on the feature name, version, purpose, exact fields, privacy notice and retention. Use only `atproto` for this client. Remove older broad permissions separately.
2. Connect with a signed, identity-only Vibe ID session. On an explicit user action request `runs.import` version 1. This creates a pending request and returns an opaque ID and expiry in Unix milliseconds.
3. Offer [Connected apps](https://vibemarket.pheise.de/account#connections) in a separate system browser tab. Sign in with the same DID. Review the recipient, choose records from one page and approve or decline there. No record values, IDs or codes belong in the link.
4. Back in the receiving app, redeem using the original OAuth session. A pending result contains no records. A declined request leaves the local list unchanged. Only a completed result carries the selected values. The one-time ID cannot be replayed. A changed record, expired approval, missing feature or provider failure must stop the import.
5. Associate each imported copy with its transfer ID and DID. Process outstanding deletion requests on connection and while the app is active. Delete the app’s copies and derived data as appropriate before acknowledging. Never confirm a failed deletion. Closing the SDK client only stops local use.

## Client API

| Platform | Construct with verified session data | Request and collect | Recipient cleanup |
| --- | --- | --- | --- |
| TypeScript | `await auth.features()` or `new FeatureClient(did, scope, send)` | `await client.request("runs.import", 1)`, then `await client.redeem(id)` | `await client.deletions()`, `await client.confirmDeletion(id)` |
| Kotlin | `FeatureClient(did, scope, send)` | `client.request("runs.import", 1)`, then `client.redeem(id)` | `client.deletions()`, `client.confirmDeletion(id)` |
| Java | `new SocialFeatures(did, scope, signedRequest)` | `client.request("runs.import", 1)`, then `client.redeem(id)` | `client.deletions()`, `client.confirmDeletion(id)` |
| Swift | `try FeatureClient(did: did, grantedScope: scope, send: send)` | `try await client.request("runs.import", version: 1)`, then `try await client.redeem(id)` | `try await client.deletions()`, `try await client.confirmDeletion(id)` |
| Python | `FeatureClient(did, scope, send)` | `client.request("runs.import", 1)`, then `client.redeem(id)` | `client.deletions()`, `client.confirm_deletion(id)` |

The signed transport is the same interface as Vault. It must support relative POST requests to `/vibe/features`, honor DPoP nonces, reject redirects and HTTP errors, and stay bound to the verified account and trusted provider. Never send provider tokens to another origin. Close clients on sign-out or account changes. Java returns futures. Swift returns a typed request and a result enum whose completed value is a JSON array encoded as Data. Other clients expose record values in `items`.

## Browser flow

This example assumes the page already connected its registered client with `browserLogin("atproto", clientId)`. Keep one feature client for the session.

```ts
import { privacyCenter } from "vibemarket-sdk"

const client = await auth.features()
const request = await client.request("runs.import", 1)
showReviewLink(privacyCenter)

// Run when the user returns from the dashboard.
async function collect() {
  const result = await client.redeem(request.id)
  if (result.status === "completed") saveCopy(result.id, result.items)
  return result.status
}

async function processDeletions() {
  for (const id of await client.deletions()) {
    await deleteLocalCopy(id)
    await client.confirmDeletion(id)
  }
}
```

The service limits each request to one page of up to 25 records. Pending requests last up to five minutes. Approval leaves at most one minute for redemption. Use a new request after a failed or uncertain delivery. The dashboard never promises recovery of third-party copies. Provider-side access, the recipient’s legal obligations and the app’s own storage remain separate concerns.
