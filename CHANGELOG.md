# Changelog

## 0.7.0 · 2026-12-15

- Add [selected transfers](docs/features.md) to TypeScript, Kotlin, Java, Swift and Python. The preview requires an enabled provider and a registered app. A user can approve specific records and fields for a one-time import.
- Give recipients APIs to process and acknowledge deletion requests. Revoking a grant alone cannot erase a previously shared copy.
- Clarify [whole-Space reads](docs/privacy.md), show separate Spaces for different audiences and include a local test of collection filtering.
- Update the running-club walkthrough, browser demo and agent instructions. Existing Vault users can keep their dedicated Spaces.

## 0.6.0 · 2026-12-13

- Kotlin adds [signed-out group profiles](docs/android.md#public-group-profiles) with Grain as the default host. Private, incomplete and untrusted responses expose no profile.
- Add typed [personal group actions](docs/android.md#group-participation) and separate admission, confirmation, cancellation and leave cleanup.
- Read [moderated snapshots and edit private shares](docs/android.md#moderated-snapshots-and-private-writes) using app-selected collections, label sources and stable keys. The app supplies the confirmation UI.
- No changes to the other language APIs or record schemas.

## 0.5.1 · 2026-12-13

- Accept the reference PDS’s resolved Space authority only when it exactly matches the verified account DID. Use this release for OAuth vaults. v0.5.0 rejects that form of the grant.

## 0.5.0 · 2026-12-13

- Add reviewed Vault clients for TypeScript, Swift, Kotlin, Java and Python. Dedicated personal Spaces for nine activity types and contacts isolate read permissions. Public creation uses a separate grant.
- Default the browser helper to identity only. Existing direct clients and records remain available. No automatic migration. See [privacy and migration](docs/privacy.md).

## 0.4.1 · 2026-12-13

- Update Kotlin to 2.5.0, coroutines to 1.11.0, JetBrains annotations to 26.1.0 and org.json to 20260814. The Kotlin JAR keeps 2.2 metadata for existing apps. See [Android setup](docs/android.md).
- Build with Gradle 9.9.4 and setuptools 84.2.1 or later. Run JVM tests with JUnit 6.1.3 and refresh the GitHub Actions workflow.
- Update the local PDS demo’s AWS SDK and Nodemailer dependencies. The [Zod advisory](SECURITY.md) still applies to AT Protocol dependencies. Public APIs and schemas are unchanged.

## 0.4.0 · 2026-12-13

- Kotlin can [read an existing shared Space](docs/android.md#read-a-shared-space) across account servers. Pages retain author identities, expose partial failures and retry failed sources. Close the reader on every logout or session change.
- Add local HTTP fixtures and compiled friend and moderated group examples. The personal library and published schemas are unchanged.

## 0.3.0 · 2026-12-13

- Load the [personal library](docs/people.md#1-open-the-library) once per sign-in. Each list has its own status, records and continuation. The existing count-only portability check remains available.
- Update OAuth client metadata for the expanded private scope. Apps with exhaustive category or activity switches should add the new cases.
- Add portable secondhand listings, photography challenges and football team preferences in all five clients. Update private Space permissions, public board collections and the [marketplace examples](docs/schemas.md).

## 0.2.0 · 2026-12-13

- Search a public index and resolve handles in all five SDKs.
- Find friends and memberships across pages. Skip existing records on repeat additions.
- Check portability for friends, memberships and private activity records independently.
- Try the browser playground or follow the [five-language walkthrough](docs/people.md).
- Start Vibe ID signup with Google verification on the dashboard.

## 0.1.1 · 2026-12-12

- Added the invitation-only Vibe ID provider and account creation via OAuth across all five SDKs.
- Added a registration button in the browser playground and a [signup walkthrough](docs/providers.md).

## 0.1.0 · 2026-12-12

First developer preview. Five language packages, a browser OAuth playground, personal Spaces, private contacts, public follows and clubs, Atmosphere Group creation hooks and public boards. Includes six category schemas, a local two-session PDS demo and language-specific setup guides.

Known limits include beta group host support, external native and server OAuth coordinators, no managed infrastructure and no network-wide membership index. See [security notes](SECURITY.md).
