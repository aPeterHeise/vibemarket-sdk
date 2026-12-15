# API field guide

For new features use [Vault](privacy.md) for a dedicated personal Space and a required action review. The direct Kotlin Space put and delete calls also require review. Older direct calls leave review to the app.

Method names below use TypeScript spelling. Python uses snake_case and takes the activity kind plus keyword fields. Swift and the JVM clients use Activity cases or classes.

| Intent | Call | Visibility |
| --- | --- | --- |
| [Search people](people.md) | searchPeople(query, cursor?, index?), resolveHandle(handle, index?) | Public directory |
| [Import selected records](features.md) | FeatureClient.request(feature, version), then redeem(id) | Managed preview, one-time copy |
| [Open a personal library](people.md#1-open-the-library) | Deprecated · openLibrary(category), then page.next() on demand | Read-only, session-bound |
| [Read an existing shared Space](android.md#read-a-shared-space) (Kotlin v0.4.0) | sharedSpaces(trustedOrigins), openSharedSpace(authorityDid, spaceType, key), records(collections, authorDid?, moderation), next(), retry() | Read-only, across authorized writers |
| [Show a public group](android.md#public-group-profiles) (Kotlin 0.6) | publicGroupProfile(groupDid, host) | Anonymous, public metadata only |
| [Participate in a group](android.md#group-participation) (Kotlin 0.6) | session.group(groupDid), status(), requestJoin(), confirm(), cancelJoinRequest(), leave() | Personal session and host service auth |
| [Read all pages](android.md#moderated-snapshots-and-private-writes) (Kotlin 0.6) | allRecords(collections), moderatedRecords(collections, sources) | Latest visible snapshot |
| [Edit a private share](android.md#moderated-snapshots-and-private-writes) (Kotlin 0.6) | space.put(collection, rkey, record, review), space.delete(collection, rkey, review) | Reviewed, personal writer repo in the selected Space |
| Check app portability | portability(category) | Read-only, per collection |
| Look up a contact | findFriend(did), addFriendOnce(did) | Personal |
| Check a club | findMembership(communityUri), joinOnce(communityUri) | Public repository |
| Create a library once | createPrivateSpace() | Personal |
| Store and retrieve | save(activity), activities(category, cursor) | Personal |
| Manage contacts | addFriend(did), friends(cursor), removeFriend(key) | Personal |
| Manage Bluesky follows | follow(did), follows(cursor), unfollow(key) | Public |
| Create and list a club | publishSpace(name, category), spaces(cursor) | Public repository |
| Record affiliation | join(communityUri), memberships(cursor), leave(key) | Public repository |
| Share an activity | publish(activity), published(category, cursor) | Public repository |
| Announce a group | declareGroup() | Group's public repo |
| Enable a public board | createPublicBoard() | Publicly readable group Space |
| Post as a member | publishToBoard(groupDid, activity) | Public board |

## A few conventions

- Library pages retain a session-bound continuation. Discard all pages and pending results when sessions change.
- The Kotlin shared reader can contact other accounts. Replace the feed with the latest page’s `visibleRecords` so removals take effect. Its `records` contains just the new entries. Call `SharedSpaceSession.close()` before switching sessions.
- Personal list methods read the current user's repository, one page at a time. Feed the optional cursor back unchanged until it is absent. Keep ranking and consent decisions in the app.
- Writes return a URI and CID. Personal list entries have an rkey. For a public row, take the last component of the AT URI. Pass this key to removeFriend, leave or unfollow. Remove records only from your own account. Deleting a public record cannot recall copies already made.
- Before adding a friend or joining, check all pages for an existing subject or community. Creates use new record keys. On timeout, re-read before retrying. Deduplicate by subject or community URI in the UI.
- Private records live under `at:space/<did>/de.pheise.vibemarket.personal/self`. Access is permissioned. The PDS and other apps authorized for this library may see records. This is not end-to-end encryption. Consider a separate space type for sensitive workloads.
- Publish actions should show a preview of the exact fields and the destination, ask for consent and expose a cancellation path. Existing private records stay private.

## Troubleshooting

| Symptom | Action |
| --- | --- |
| SpaceAlreadyExists | Skip creation and load the library. Every private call checks the personal policy. |
| SpaceNotFound | Offer creation only for the user’s own personal library with consent. For a shared Space, check the address and access with the authority. Never fall back to a public record. |
| 401 or 403 | Check the signed DID, authority, Space key and action. Check collection grants for writes. An app-password session cannot use Spaces. |
| Unable to retrieve space declarations | Use the explicit collection scopes from the SDK and include them in client metadata. |
| Cannot sign in locally | Use 127.0.0.1 consistently and keep the callback path unchanged. |
| Group visible but cannot post | Check membership, role IDs, write scope and board creation with the host. |
| Unsupported method | Check the PDS version. Offer private local drafts if the provider lacks Spaces. |
| Duplicate membership | Compare the community URI rather than counting rows. Remove only keys the user confirms. |

[OAuth permission reference](https://atproto.com/guides/permission-requests) · [Groups](providers.md) · [Activities](schemas.md)
