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
.venv/bin/python -m pip install build
.venv/bin/python -m build --wheel python -o artifacts
swift test
scripts/ios.sh
(cd artifacts && shasum -a 256 *.jar *.whl *.zip *.tgz > SHA256SUMS)
```

[GitHub Actions](https://github.com/aPeterHeise/vibemarket-sdk/actions) builds both sets of packages. [GitHub Releases](https://github.com/aPeterHeise/vibemarket-sdk/releases) holds versioned downloads. Download SHA256SUMS alongside the assets. On macOS run `shasum -a 256 -c SHA256SUMS` in the folder containing all files. On Linux use `sha256sum -c SHA256SUMS`. For one file, compare its hash with the matching line.

The reference-PDS demo exercises two real sessions in TypeScript with a local identity-directory stub. Other language tests use injected transports. The browser playground exercises real OAuth providers, separately from CI. Never use a production account in automated tests.
