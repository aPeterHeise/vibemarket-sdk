# Space read boundaries

The [official response to proposal issue #150](https://github.com/bluesky-social/proposals/issues/150#issuecomment-7710522418) confirms that read access covers the entire repository in a Space. Use distinct Space types for data with different readers.

## Running club example

A training app that needs the full running history can request the [running Vault](../lexicons/vault.running.json). A [friend Vault](../lexicons/vault.friend.json) requires its own grant.

```text
atproto space:de.pheise.vibemarket.vault.running?skey=self&collection=space.for-my.activity&action=read_self
```

[Proposal 0016](https://github.com/bluesky-social/proposals/tree/main/0016-permissioned-data#oauth-scopes) gives this app read and sync access to the holder’s entire repository in that Space, including future records while authorized. A writer could add an unexpected collection. Enforce content restrictions at the source before promising them to users.

For selected runs or fields, let the user review a limited export at the source. Keep the receiving app’s credentials separate from the source’s access to the [legacy mixed Space](../lexicons/personal.json). Revoke older broad grants independently.

## Local checks

Run from the SDK root with Node 24.

```sh
npm ci
npm ci --prefix examples/switch
npm run demo
```

The [checks](../examples/switch/check-collection-read.mjs) use the reference OAuth matcher to verify the Space type, key, authority and action. Changing only the collection leaves read access unchanged.

The [local export fixture](../examples/switch/collection-read.mjs) separately restricts lookups and pagination to a source-selected activity collection in the mixed Space. It checks access across two readers, including revocation and rejected contact queries. It returns full activity records. A one-time handoff of selected fields needs additional service logic. The fixture uses disposable accounts and does not test OAuth issuance or a live provider.

Related issues cover [permission documentation](https://github.com/bluesky-social/atproto-website/issues/850) and [Space keys on the authorization screen](https://github.com/bluesky-social/atproto/issues/6165).
