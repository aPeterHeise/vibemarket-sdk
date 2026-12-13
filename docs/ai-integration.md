# Add VibeMarket to your app

Paste the following into your coding agent from the root of your app. Change the first line to fit your project. You can also save the instructions in your project’s agent guidance file.

```text
Integrate VibeMarket SDK v0.4.0 for a running club. Detect my stack.
Read https://github.com/aPeterHeise/vibemarket-sdk/tree/v0.4.0 and the matching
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
Follow docs/people.md. Use openLibrary after sign-in and load more on demand.
Distinguish empty, partial, denied, missing Space and unavailable data.
For an existing shared Space on Kotlin, follow docs/android.md. Configure
trusted origins, request read access for the intended Space and explain
that collection filters do not restrict read grants. Apply moderation before
display, render visibleRecords and close the reader on session changes.
Discard pages and continuations on sign-out. Offer searchPeople and resolveHandle.
Explain which public index receives searches. Confirm the selected DID.
Use findFriend and addFriendOnce privately. Use findMembership and joinOnce
for public affiliations only after confirmation. Use Python snake_case.
Read existing memberships on sign-in. Paginate. Show loading, empty, retry,
permission-denied and sign-out states. Clear user data from the UI on logout.
Create a personal Space only with consent. Add private friends by DID.
Use space.for-my.activity for running. Never send GPS, biometrics or a dating
profile into public records. Show exactly what will be published, then obtain
confirmation. If Spaces are unavailable, keep drafts local or fail closed.
Test two sessions on one DID, a second DID, denied permissions, duplicates
and private data isolation. Use local fixtures. Never make live writes or deploy.
Run my tests and report the changed files, setup steps and remaining limitations.
```

For other categories substitute the collection from [the schema guide](schemas.md). Create an account with the chosen provider outside the chat. Never paste passwords or tokens into your agent.
