# Add VibeMarket to your app

Use the [website prompt builder](https://vibemarket.pheise.de/#agent) to choose a language, category and providers. The generated prompt includes a private friends list, people search and membership recovery. Choose the smallest set of features your app needs. The [Kotlin guide](android.md#public-group-profiles) also covers anonymous group previews, member actions, moderated feeds and reviewed private shares.

Paste the following into your coding agent from the root of your app. You can also save the instructions in your project’s agent guidance file.

```text
Integrate VibeMarket SDK v0.7.0 for my app. Detect my stack.
Read https://github.com/aPeterHeise/vibemarket-sdk/tree/v0.7.0 and the matching
docs/web.md, android.md, ios.md, java.md or python.md, plus docs/providers.md.
Inspect my auth and storage first. Preserve existing behavior and unrelated files.
Install the release package. Verify SHA256SUMS. Use my existing UI conventions.
Add AT Protocol sign-in via OAuth. Recommend Vibe ID for new accounts.
Link signup to https://vibemarket.pheise.de/account and use
https://id.vibemarket.pheise.de for Vibe ID OAuth. Support existing
Eurosky, Bluesky and self-hosted users with handle discovery and a
configurable PDS. Keep secrets out of code. Use the signed session's DID as
the user key. Never link an old account without verifying ownership of both.
Provide separate, configurable Atmosphere Group hosting (Grain by default).
Keep group and personal OAuth sessions separate. Use prompt=create for a new
group. Explain host restrictions. Do not silently downgrade to a public club.
Read docs/privacy.md. Begin with identity alone. Use Vault for new private
actions. Request one feature grant at a time and verify actual granted scopes.
Show operator, purpose, audience and preview. Require an active decision.
Do not request privateScope or call openLibrary automatically. Never assume
a collection filter limits reading. Do not mix public and private grants.
For selected imports read docs/features.md. Require a registered recipient
and an enabled provider. Never fall back to whole-Space access.
Distinguish empty, partial, denied, missing Space and unavailable data.
For Kotlin apps with groups, follow docs/android.md. Use publicGroupProfile
before sign-in. Pin the chosen host and trusted identity origins. Let the SDK
handle anonymous credentials and signing. Show the name, description and join
policy only on success. Clear stale data on denial or failure. Never retry
private metadata using a personal session automatically.
For participation, use the personal sharedSpaces session and session.group.
Read status() before offering requestJoin(), confirm(), cancelJoinRequest()
or leave() as separate user actions. Distinguish pending approval, missing
confirmation, denied access and server errors. On CLEANUP_REQUIRED retry
only removeConfirmation(). Never infer non-membership from a hidden Space.
For an existing Kotlin group feed, explain Space-wide access before consent.
Use openSharedSpace and moderatedRecords with app-selected collections and
required label sources including members and content. Check status and
authorErrors. Render only the latest visibleRecords. Hide the feed if
moderation fails. Close the session on logout or account change.
If private sharing is requested, let the user choose the exact destination.
Use put and delete with a stable saved rkey and a SpaceWriteReview callback.
Show the exact payload, account, audience and destination. Require confirmation
each time. Keep dating profiles and sensitive personal data out of group Spaces.
Test signed-out profiles, hidden metadata, untrusted hosts, changing takedowns
and repeat writes with the same key using local fixtures.
For contacts use a separate friend vault with list, saveContact and remove.
Offer searchPeople only after explaining the external directory. Confirm
the selected DID. A saved contact grants no access. Never silently migrate.
Recover existing memberships. Use findMembership and joinOnce for public
affiliations only after confirmation. Show group admission separately.
Use the naming conventions of the selected language. Show loading, empty, retry and permission-denied states.
Clear user data, pending results and continuations on sign-out or session change.
Choose the matching schema from docs/schemas.md. Never send GPS, biometrics or a dating
profile into public records. Show exactly what will be published, then obtain
confirmation. If Spaces are unavailable, keep drafts local or fail closed.
Test two sessions on one DID, a second DID, denied permissions, duplicates
and private data isolation. Use local fixtures. Never make live writes or deploy.
Run my tests and report the changed files, setup steps and remaining limitations.
```

For other categories substitute the collection from [the schema guide](schemas.md). Create an account with the chosen provider outside the chat. Never paste passwords or tokens into your agent.
