# Which data should apps share?

What would you miss if you switched apps tomorrow? Your finished books, your garden journal, the songs your band rehearsed? Tell us about one thing you’d like to take with you.

**[Suggest a schema](https://github.com/aPeterHeise/vibemarket-sdk/issues/new?template=schema.md)** · [See an example proposal](#propose-a-schema) · [Contribute a draft](../CONTRIBUTING.md#contribute-a-schema)

A sentence and a fictional example are enough to start. You don’t need to know AT Protocol or write code.

## Supported categories

A schema describes the fields two apps agree to read. In AT Protocol that definition is called a **Lexicon**. Use the same collection in both apps. Store DIDs and record URIs because handles can change.

All nine categories ship in [v0.4.0](https://github.com/aPeterHeise/vibemarket-sdk/releases/tag/v0.4.0). The names below are fictional examples from the [app marketplace](https://vibemarket.pheise.de/#market).

| Category and example | Collection | Example input in JavaScript |
| --- | --- | --- |
| [Running](../lexicons/for-my/activity.json) · Isar Pace | space.for-my.activity | `{kind:"running", day:"2026-06-30", meters:5000, seconds:1500}` |
| [Dating](../lexicons/dating.json) · Munich First Dates | de.pheise.vibemarket.dating | `{kind:"dating", introduction:"Hi", interest:"Pottery"}` |
| [Meetup](../lexicons/meetup.json) · Elbe Supper Club | de.pheise.vibemarket.meetup | `{kind:"meetup", title:"Sunday supper", startsAt:"2026-06-28T17:00:00Z"}` |
| [Music](../lexicons/music.json) · Spree Listening Club | de.pheise.vibemarket.music | `{kind:"music", artist:"The Example", track:"Night Train"}` |
| [Gaming](../lexicons/gaming.json) · Friday Co-op Crew | de.pheise.vibemarket.gaming | `{kind:"gaming", game:"Moon Base", mode:"co-op"}` |
| [Learning](../lexicons/learning.json) · Rhine Pottery School | de.pheise.vibemarket.learning | `{kind:"learning", topic:"Wheel throwing", minutes:20}` |
| [Secondhand](../lexicons/secondhand.json) · Leipzig Flea Market | de.pheise.vibemarket.secondhand | `{kind:"secondhand", item:"Denim jacket", condition:"Used", euroCents:1500}` |
| [Photography](../lexicons/photography.json) · Elbe Photo Walks | de.pheise.vibemarket.photography | `{kind:"photography", theme:"Reflections", prompt:"Catch the skyline in a puddle"}` |
| [Football](../lexicons/football.json) · Ruhr Matchday | de.pheise.vibemarket.football | `{kind:"football", team:"Ruhr FC", competition:"City Cup"}` |

Use `save` for a private copy. Publishing creates a separate public record and requires a separate choice. Dating stays private. Treat records from other apps as untrusted. Never copy unknown fields into public records.

### New in v0.3.0

- **Secondhand** carries an asking price in whole euro cents from 0 to 2,147,483,647. Zero means free. A jacket listed at €15 uses `1500`. Keep pickup addresses, contact details and payment information out of every field. The SDK handles listing records only. It does not process orders or payments.
- **Photography** carries the creative challenge. Images, EXIF data and locations stay out of the record.
- **Football** carries a team and competition to follow. Apps provide their own fixtures and scores.

Use `Activity.Listing`, `Activity.PhotoChallenge` and `Activity.TeamFollow` in Kotlin or Java. Swift uses `.listing`, `.photoChallenge` and `.teamFollow`. Python takes the kind first, for example `sdk.save("secondhand", item="Denim jacket", condition="Used", euro_cents=1500)`. All five clients write `euroCents` on the wire.

Update the collections requested in your OAuth client metadata and ask users to authorize new access before reading or saving these records. Existing sessions may lack permission. Show a private draft if the host cannot use the new collection.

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

Reading history is an example proposal and has no SDK collection yet.

1. [Look for a related proposal](https://github.com/aPeterHeise/vibemarket-sdk/issues?q=is%3Aissue%20%22%5BSchema%5D%22). If you find one, add an example from your app. A second use case helps identify the fields both apps need.
2. [Open a schema suggestion](https://github.com/aPeterHeise/vibemarket-sdk/issues/new?template=schema.md). GitHub issues are public. Use made-up data and leave out personal details, credentials and private links.
3. Already have a Lexicon? Link to its public source and license, or [send a draft in a pull request](../CONTRIBUTING.md#contribute-a-schema). We can discuss reuse, privacy and compatibility before anyone implements a new collection.

If you’re [listing an app](https://vibemarket.pheise.de/#submit) while its category is under discussion, choose **Others** and describe your fields and privacy choices. You can also link a public schema file. Listing an app doesn’t add a schema to the SDK.

## Implementation notes

The date for a run is encoded as noon UTC with day precision, the distance as a decimal string in metres and moving time in seconds. The creation timestamp is exact. When importing from other apps, filter sport for run, since the collection covers multiple sports.

The running Lexicons come from [for-my.space](https://www.for-my.space/) by Treeline and Kimbia, [beta source](https://tangled.org/larakin.systems/for-my), with the original [MIT license](../lexicons/for-my/LICENSE). The other eight examples are VibeMarket proposals. They are bundled locally and have not been registered in public Lexicon infrastructure. Regenerate them with `node scripts/lexicons.mjs`.
