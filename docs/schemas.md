# Which data should apps share?

What would you miss if you switched apps tomorrow? Your finished books, your garden journal, the songs your band rehearsed? Tell us about one thing you’d like to take with you.

**[Suggest a schema](https://github.com/aPeterHeise/vibemarket-sdk/issues/new?template=schema.md)** · [See an example proposal](#propose-a-schema) · [Contribute a draft](../CONTRIBUTING.md#contribute-a-schema)

A sentence and a fictional example are enough to start. You don’t need to know AT Protocol or write code.

## Supported categories

A schema describes the fields two apps agree to read. In AT Protocol that definition is called a **Lexicon**. Use the same collection in both apps. Store DIDs and record URIs because handles can change.

| Category | Collection | Example input in JavaScript |
| --- | --- | --- |
| [Running](../lexicons/for-my/activity.json) | space.for-my.activity | `{kind:"running", day:"2026-06-30", meters:5000, seconds:1500}` |
| [Dating](../lexicons/dating.json) | de.pheise.vibemarket.dating | `{kind:"dating", introduction:"Hi", interest:"Pottery"}` |
| [Meetup](../lexicons/meetup.json) | de.pheise.vibemarket.meetup | `{kind:"meetup", title:"Book club", startsAt:"2026-06-30T12:00:00Z"}` |
| [Music](../lexicons/music.json) | de.pheise.vibemarket.music | `{kind:"music", artist:"The Example", track:"Side B"}` |
| [Gaming](../lexicons/gaming.json) | de.pheise.vibemarket.gaming | `{kind:"gaming", game:"Chess", mode:"rapid"}` |
| [Learning](../lexicons/learning.json) | de.pheise.vibemarket.learning | `{kind:"learning", topic:"Italian", minutes:20}` |

Use `save` for a private copy. Publishing creates a separate public record and requires a separate choice. Dating stays private. Treat records from other apps as untrusted. Never copy unknown fields into public records.

## Propose a schema

Imagine a reader switching from a reading tracker to a book club app. Here’s a complete proposal you could send us.

> **Reading history**
>
> I want my book club app to show books I finished in my tracker so I don’t have to enter them again.
>
> **One example**
>
> I finished *The Example Book* by Sam River in June 2026.
>
> **Privacy**
>
> Keep my history private. Let me share a single title and author with my club after I confirm. Leave my notes and reading times out of the shared record.

Reading history is an example proposal. The six categories above are the ones available today.

1. [Look for a related proposal](https://github.com/aPeterHeise/vibemarket-sdk/issues?q=is%3Aissue%20%22%5BSchema%5D%22). If you find one, add an example from your app. A second use case helps identify the fields both apps need.
2. [Open a schema suggestion](https://github.com/aPeterHeise/vibemarket-sdk/issues/new?template=schema.md). GitHub issues are public. Use made-up data and leave out personal details, credentials and private links.
3. Already have a Lexicon? Link to its public source and license, or [send a draft in a pull request](../CONTRIBUTING.md#contribute-a-schema). We can discuss reuse, privacy and compatibility before anyone implements a new collection.

If you’re [listing an app](https://vibemarket.pheise.de/#submit) while its category is under discussion, choose **Others** and describe your fields and privacy choices. You can also link a public schema file. Listing an app doesn’t add a schema to the SDK.

## Implementation notes

The date for a run is encoded as noon UTC with day precision, the distance as a decimal string in metres and moving time in seconds. The creation timestamp is exact. When importing from other apps, filter sport for run, since the collection covers multiple sports.

The running Lexicons come from [for-my.space](https://www.for-my.space/) by Treeline and Kimbia, [beta source](https://tangled.org/larakin.systems/for-my), with the original [MIT license](../lexicons/for-my/LICENSE). The other five examples are VibeMarket proposals. They are bundled locally and have not been registered in public Lexicon infrastructure. Regenerate them with `node scripts/lexicons.mjs`.

### Why music, gaming and learning?

Large active communities offer a useful starting signal. [Spotify](https://newsroom.spotify.com/2026-02-10/spotify-q4-2025-earnings/) reported 751 million monthly active users in Q4 2025, [Microsoft Gaming](https://www.microsoft.com/en-us/investor/events/fy-2025/earnings-fy-2025-q4) reported 500 million in its fiscal Q4 2025 call and [Duolingo](https://www.sec.gov/Archives/edgar/data/1562088/000162828026012246/q4fy25duolingo12-31x25shar.htm) reported 133.1 million in Q4 2025. These are individual platform figures with different definitions. They do not measure market share or potential VibeMarket customers.
