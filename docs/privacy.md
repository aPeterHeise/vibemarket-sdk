# Privacy controls for developers

**Start with identity only.** Ask for access when someone opens a feature. A new app can read an existing dedicated Space only after its own authorization. An app listing, membership or shared DID grants no private access.

```mermaid
flowchart LR
    A["User opens a feature"] --> B["OAuth · one grant"]
    B --> C{"Vault checks scope"}
    C -->|Exact match| D{"Review the action"}
    C -->|Other grant| X["Stop · no data request"]
    D -->|Decline| X
    D -->|Allow| E{"Destination"}
    E -->|Private| F["Check personal Space policy"]
    F -->|Matches| G["Read or write one Space"]
    F -->|Unexpected| X
    E -->|Explicit publication| H["Create public copy"]
    style X fill:#fee2e2,color:#711
    style G fill:#c6f6d5,color:#143
    style H fill:#ffedd5,color:#721
```

For one-time imports, see [managed transfers](features.md). The SDK preview requires the matching Vibe ID service and account dashboard.

## Choose a boundary before you ask

| Mode | OAuth capabilities | User sees |
|---|---|---|
| Identity | `atproto` | Account provider, client identity and DID |
| Vault read | Own repository in one specific Space | All own records in that Space, including future records while authorized |
| Vault edit | Read plus Space creation, record creation and deletion | Full capability before OAuth, then a review for each operation |
| Vault publish | Create in one public repo collection | Exact JSON, account, destination and public copying risk |

A personal Space uses the type `de.pheise.vibemarket.vault.<kind>`, the current account as default authority and the explicit key `self`. All five clients produce the same scope string. To read saved runs, request the following scope.

```text
atproto space:de.pheise.vibemarket.vault.running?skey=self&collection=space.for-my.activity&action=read_self
```

**The Space is the read boundary.** Under [proposal 0016](https://github.com/bluesky-social/proposals/tree/main/0016-permissioned-data#oauth-scopes), `read_self` ignores collection for reads. The extra collection parameter identifies the schema and bounds applicable writes. Keep unrelated records out of the Space, including from other clients. The [upstream decision](https://github.com/bluesky-social/proposals/issues/150#issuecomment-7710522418) confirms that separate read audiences need separate Spaces. The Space declaration lists expected collections. A managed host must enforce any stricter rules on what writers can add. Spaces are [not end-to-end encrypted](https://atproto.com/specs/space).

```mermaid
flowchart TB
    A["Running app A"] -->|edit grant| M["Running vault"]
    B["Running app B"] -->|read grant| M
    C["Contacts app"] -->|separate grant| F["Friend vault"]
    D["Dating app"] -->|separate grant| P["Dating vault"]
    M -. "selected export at source" .-> E["Selected copy · managed transfer preview"]
    style M fill:#dbeafe,color:#123
    style F fill:#fef3c7,color:#432
    style P fill:#fce7f3,color:#412
```

## Wiring the same decision in five languages

Use the verified DID, actual granted scope from the OAuth session and its signed transport. Never substitute the requested scope for the returned scope. Include all planned scopes in HTTPS client metadata, request one feature per session and reauthorize on a mismatch. Vault compares exact scope tokens, ignoring token order. From 0.5.1, the reference PDS can expand the implicit self authority to the verified account DID. Any other authority is rejected. An equivalent but differently serialized token may require a new grant. Bind one vault to one account and close it on logout, revocation or account change.

The following snippets assume your app supplies a signed transport and a review screen. Each reviewer receives operator, purpose, DID, action, collection, destination and preview. Only an explicit positive decision proceeds. A callback that always returns true removes the user protection. On servers, await a verified user decision for the same operation. Never let a background task invent approval.

### TypeScript

```ts
const scope = vaultScope("running", "read") // request via browserLogin
const runs = await auth.vault({
  kind: "running", access: "read", operator: "Isar Pace",
  purpose: "Show saved runs", review: showReviewSheet
})
const page = await runs.list()
```

### Kotlin

```kotlin
val scope = Vault.scope("running", Access.READ)
val runs = Vault(did, "running", Access.READ, "Isar Pace", "Show saved runs",
    grantedScope, transport) { request -> showReviewSheet(request) }
val page = runs.list()
```

### Swift

```swift
let scope = try Vault.scope("running", .read)
let runs = try Vault(did: did, kind: "running", access: .read,
    operatorName: "Isar Pace", purpose: "Show saved runs",
    grantedScope: grantedScope, send: signedRequest, review: showReviewSheet)
let page = try await runs.list()
```

### Java

```java
String scope = Vault.scope("running", Access.READ);
var runs = new SocialVault(did, "running", Access.READ, "Isar Pace",
    "Show saved runs", grantedScope, signedRequest, this::showReviewSheet);
var page = runs.list(); // CompletableFuture<JSONObject>
```

### Python

```python
from vibemarket import Vault, vault_scope
scope = vault_scope("running", "read")
runs = Vault(did, send, kind="running", access="read", operator="Isar Pace",
              purpose="Show saved runs", granted_scope=granted_scope,
              review=show_review_sheet)
page = runs.list()
```

Use `list(cursor)` for the next page (Swift `list(cursor:)`). In edit mode call `create()` only for confirmed SpaceNotFound, `save(activity)` for a matching category, `saveContact(did)` for the friend vault, and `remove(rkey)` for private removal. Python uses `save(meters=5000, seconds=1500, day="2026-06-30")` and `save_contact(did)`. A separate publish client takes `publish(activity)` or the matching Python fields. Display the receipt and keep a way to remove the public copy using the account provider. The SDK never publishes a contact or dating record via Vault. Treat all third-party values as untrusted. Do not put sensitive data in free text.

## What to build around the SDK

| Control | SDK 0.5 | PDS or app responsibility |
|---|---|---|
| Review | Requires an affirmative decision before each Vault action | Provide an accessible refusal path, display the actual operator, retention, lawful basis, recipients, fields and notice. Explain the grant before redirect. |
| Access | Rejects mismatched grants, category switches and unexpected policies | PDS enforces access for all clients. Use a trusted provider, check grants on renewal and revoke older broad grants. |
| Public vs private | Separate modes and personal Spaces | Public groups can have private content. Check each group policy. A public affiliation is a separate public record. |
| Withdrawal | Closing Vault stops future calls and discards late results | Revoke at the provider, stop jobs, clear views, handle copies and notify recipients. Closing cannot undo an in-flight write. |
| Compliance | Review data is available to your handler | Keep minimal versioned evidence, implement rights and deletion, assess each legal basis and transfers. Hosted legal workflows are planned. |

OAuth grants are technical permissions. A product confirmation may be separate from consent as a legal basis. When relying on consent, make it informed, specific, freely given, provable and as easy to withdraw as to give. Assess special categories separately. See [GDPR](https://eur-lex.europa.eu/eli/reg/2016/679/oj/eng) and [EDPB guidance](https://www.edpb.europa.eu/documents/guideline/guidelines-052020-on-consent-under-regulation-2016679_en). No SDK can certify an app's compliance.

## Migration and failure cases

1. `privateScope` and `openLibrary` are deprecated. Stop requesting `privateScope`. The legacy `personal/self` contains contacts and unrelated categories. `openLibrary` reads three lists. A new client never needs that permission to consume a new Vault.
2. In a trusted source app let the user select records, preview the destination and copy allowed fields to a fresh Vault. No automatic migration or deletion. For one item only, perform selection at the source without giving the recipient a full Vault grant.
3. Revoke older access separately. Refusal, a missing feature or a host that cannot enforce the boundary must leave data local or stop. Never retry with a broader scope or public write. Keep unknown errors separate from an empty list.
4. Test with two sessions of one DID, another account, expired grants, a wrong Space, revoked access, duplicates, failed pagination and an account switch while a dialog is open. The raw client, legacy library and group APIs remain outside Vault. Review those actions separately.
