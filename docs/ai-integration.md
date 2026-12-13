# Add VibeMarket to your app

Use the [website prompt builder](https://vibemarket.pheise.de/#developers) to choose a language, category and providers. The generated prompt includes a private friends list, people search and membership recovery. Use your selected settings in place of the running example below.

For a running club, paste the following into your coding agent from the root of your app. You can also save the instructions in your project’s agent guidance file.

```text
Integrate VibeMarket SDK v0.4.1 for a running club. Detect my stack.
Read https://github.com/aPeterHeise/vibemarket-sdk/tree/v0.4.1 and the matching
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
Implement a private Friends screen in the existing UI. Render the library's
friends list, deduplicate by DID and load further pages on demand. Include
searchPeople and resolveHandle. Explain which public index receives queries.
Confirm the person and DID. Use findFriend for saved status, addFriendOnce
to save privately and removeFriend with the saved record key after confirmation.
Refresh after changes. Saving a contact must never trigger an invitation,
a public follow or an access grant. Ask before creating a personal Space.
Recover existing memberships. Use findMembership and joinOnce for public
affiliations only after confirmation. Show group admission separately.
Use Python snake_case. Show loading, empty, retry and permission-denied states.
Clear user data, pending results and continuations on sign-out or session change.
Use space.for-my.activity for running. Never send GPS, biometrics or a dating
profile into public records. Show exactly what will be published, then obtain
confirmation. If Spaces are unavailable, keep drafts local or fail closed.
Test two sessions on one DID, a second DID, denied permissions, duplicates
and private data isolation. Use local fixtures. Never make live writes or deploy.
Run my tests and report the changed files, setup steps and remaining limitations.
```

For other categories substitute the collection from [the schema guide](schemas.md). Create an account with the chosen provider outside the chat. Never paste passwords or tokens into your agent.
