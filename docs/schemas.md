# Which data should apps share?

The category users choose in VibeMarket maps to a collection. Pick the same collection in the second app. Store DIDs and record URIs, since handles can change.

| Category | Collection | Example input in JavaScript |
| --- | --- | --- |
| [Running](../lexicons/for-my/activity.json) | space.for-my.activity | `{kind:"running", day:"2026-06-30", meters:5000, seconds:1500}` |
| [Dating](../lexicons/dating.json) | de.pheise.vibemarket.dating | `{kind:"dating", introduction:"Hi", interest:"Pottery"}` |
| [Meetup](../lexicons/meetup.json) | de.pheise.vibemarket.meetup | `{kind:"meetup", title:"Book club", startsAt:"2026-06-30T12:00:00Z"}` |
| [Music](../lexicons/music.json) | de.pheise.vibemarket.music | `{kind:"music", artist:"The Example", track:"Side B"}` |
| [Gaming](../lexicons/gaming.json) | de.pheise.vibemarket.gaming | `{kind:"gaming", game:"Chess", mode:"rapid"}` |
| [Learning](../lexicons/learning.json) | de.pheise.vibemarket.learning | `{kind:"learning", topic:"Italian", minutes:20}` |

Use save for a private copy. Publishing creates a separate public record. The date for a run is encoded as noon UTC with day precision, the distance as a decimal string in metres and moving time in seconds. The creation timestamp is exact. When importing from other apps, filter sport for run, since the collection covers multiple sports. Treat records from other apps as untrusted. Do not copy unknown fields into public records.

The running Lexicons come from [for-my.space](https://www.for-my.space/) by Treeline and Kimbia, [beta source](https://tangled.org/larakin.systems/for-my), with the original [MIT license](../lexicons/for-my/LICENSE). The other five examples are VibeMarket proposals. They are bundled locally and have not been registered in public Lexicon infrastructure. Regenerate them with `node scripts/lexicons.mjs`.

### Why the other three?

Large active communities offer a useful starting signal. [Spotify](https://newsroom.spotify.com/2026-02-10/spotify-q4-2025-earnings/) reported 751 million monthly active users in Q4 2025, [Microsoft Gaming](https://www.microsoft.com/en-us/investor/events/fy-2025/earnings-fy-2025-q4) reported 500 million in its fiscal Q4 2025 call and [Duolingo](https://www.sec.gov/Archives/edgar/data/1562088/000162828026012246/q4fy25duolingo12-31x25shar.htm) reported 133.1 million in Q4 2025. These are individual platform figures with different definitions. They do not measure market share or potential VibeMarket customers.
