# Contributing to VibeMarket

Start with the [local app switch](README.md#try-it-in-two-minutes). Reproduce the behavior with a small synthetic example and open an issue before a breaking API or schema change.

1. Fork the repo and create a branch. Keep the change focused.
2. Add a failing test for a bug, or a runnable example for a new feature. Use an injected transport. No live accounts.
3. Keep the same wire format across languages. Update the schema generator and the relevant tutorials. Preserve old records and explicit public consent.
4. Run the [checks for your platform](docs/testing.md). Include the commands, results and any device coverage gaps in your pull request.

## Contribute a schema

**Have an idea?** [Suggest a schema](https://github.com/aPeterHeise/vibemarket-sdk/issues/new?template=schema.md) in plain English. Describe what someone should be able to take between two apps. The [reading history example](docs/schemas.md#propose-a-schema) shows how little you need to get started.

**Prefer a pull request?** Add a short Markdown draft under `docs/proposals/<category>.md` on your branch. You can copy these headings. A proposal can stand on its own without changing any SDK.

```md
# Category name
## What travels between two apps?
## One fictional example
## Minimum fields, units and optional values
## Private data and explicit sharing choices
## Related schemas, licenses and open questions
```

Link any related issue. If there’s an existing public Lexicon, explain whether the apps can reuse it. Keep drafts outside `lexicons/` so they won’t be mistaken for supported records.

**Ready to implement?** Start with [the generator](scripts/lexicons.mjs) and compare [Learning](lexicons/learning.json) with [Dating](lexicons/dating.json). Review the community category enum, personal Space, board allowlist and OAuth scopes. Regenerate with `node scripts/lexicons.mjs`. Check the diff for unexpected changes to existing schemas.

Use the same fictional record in each SDK. Add tests for a valid round trip, invalid fields and denied access. For private-only data, verify public writes fail. Run the [platform checks](docs/testing.md) and list any remaining work in the pull request. Update the supported categories when the implementation is ready.

By contributing you agree that your work may be distributed under this repository's MIT license. Keep third-party licenses intact. Follow our [code of conduct](CODE_OF_CONDUCT.md).
