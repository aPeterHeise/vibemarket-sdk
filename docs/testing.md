# Run the checks and build packages

From the repository root, use Node 24, JDK 17, Python 3.10+ and Xcode on macOS. No live credentials are needed.

```sh
mkdir -p artifacts
npm ci
npm test
npm ci --prefix examples/switch
npm run demo
npm pack --pack-destination artifacts
android/gradlew -p android test jar :java-sdk:standalone
cp android/build/libs/vibemarket-*.jar java/build/libs/vibemarket-java-*.jar artifacts/
python3 -m unittest discover -s python
python3 -m venv .venv
.venv/bin/python -m pip install --upgrade build
.venv/bin/python -m build --wheel python -o artifacts
swift test
scripts/ios.sh
(cd artifacts && shasum -a 256 *.jar *.whl *.zip *.tgz > SHA256SUMS)
```

[GitHub Actions](https://github.com/aPeterHeise/vibemarket-sdk/actions) builds both sets of packages. [GitHub Releases](https://github.com/aPeterHeise/vibemarket-sdk/releases) holds versioned downloads. Download SHA256SUMS alongside the assets. On macOS run `shasum -a 256 -c SHA256SUMS` in the folder containing all files. On Linux use `sha256sum -c SHA256SUMS`. For one file, compare its hash with the matching line.

`npm test` also [checks the examples](../tests/examples.test.mjs). It compiles the TypeScript snippets from the README and developer guides against the package exports and checks the HTML for the controls referenced by the browser examples. To exercise the UI, follow the [quickstart](../README.md#quickstart) in a fresh directory.

The reference-PDS demo exercises two real sessions in TypeScript with a local identity-directory stub. Its npm overrides update the AWS SDK and Nodemailer while the upstream dependencies pin older versions. The demo uses disk storage and sends no email. It does not test S3 or SMTP. Other language tests use injected transports. The browser playground exercises real OAuth providers, separately from CI. Never use a production account in automated tests.

## Managed transfers

The [new client](features.md) is covered by the TypeScript, Kotlin, Java, Swift and Python suites. For the signed provider checks, run `node ../atproto-service/provider/local-features.mjs .` from a built SDK checkout with the switch dependencies installed. The fixture creates a temporary PDS and loopback identity directory.

## Shared Space reads

Run `android/gradlew -p android :test --tests '*SharedSpaceTest'`. The [fixture](../android/src/test/kotlin/SpaceFixture.kt) maps the expected HTTPS destinations onto five independent loopback HTTP servers. It checks P-256 signatures using the public key advertised at authorization, rejects unexpected methods, checks OAuth isolation and runs both [feed examples](../android/src/test/kotlin/SharedFeeds.kt). Synthetic tokens exercise claim binding. The fixture does not test TLS, a real issuer’s validation or live host policies.

These request counts are asserted in [SharedSpaceTest](../android/src/test/kotlin/SharedSpaceTest.kt). Each list fits one page. There are no writes of app data.

| First load | DID lookups | Delegations and authorizations | Writer lists | Record lists including labels | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Authority’s own friend feed | 1 | 2 | 0 | 1 | 4 |
| Two authors on separate servers | 3 | 2 | 1 | 2 | 8 |
| Same authors with two required label sources | 5 | 6 | 1 | 4 | 16 |
| One of those authors blocked | 4 | 6 | 1 | 3 | 14 |

When one of two authors fails, retrying fetches one author page and leaves the successful author’s record request count at one. Fresh checks can cost more requests than a cached credential. Additional writer pages, label pages and OAuth refreshes change these totals.

## Kotlin group and private write fixtures

Run `android/gradlew -p android :test --tests '*GroupTest' --tests '*SpaceActionsTest'`. [GroupTest](../android/src/test/kotlin/GroupTest.kt) routes a synthetic Grain profile to the loopback verifier. It checks signed pagination without delegation, private and disallowed hosts, credential binding, the two sides of membership and recovery after a failed leave cleanup. [SpaceActionsTest](../android/src/test/kotlin/SpaceActionsTest.kt) covers changing label sources, cross-session isolation, policy checks and reviewed updates at stable addresses. These tests make no live group calls.
