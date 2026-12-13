# Security

Report issues privately to dev@pheise.de. Include the package version, platform and a synthetic reproduction. Never send tokens, passwords, private records or GPS traces.

This is a developer preview. Use OAuth for user-facing apps. The optional official browser OAuth peer and development tools currently depend on Zod 3. npm audit flags [GHSA-mrhx-c7xc-m3w5](https://github.com/advisories/GHSA-mrhx-c7xc-m3w5). There was no compatible upstream fix at release testing. Review dependency updates and exposure before deploying. The TypeScript core has no runtime dependencies.

Only allow trusted provider origins. Use per-account secure storage. Do not cache authentication responses or forward credentials across origins. Application passwords are limited development sessions and have no built-in refresh here. Review current [AT Protocol production guidance](https://atproto.com/guides/going-to-production) before enabling real data.

For [shared reads](docs/android.md#read-a-shared-space), bind a fresh reader to each OAuth session. Close it before replacing credentials. Configure trusted HTTPS origins independently of user input and DID documents. Disable redirects and sensitive logging in the personal adapter. Review any process-wide cookie, authenticator or HTTP tracing configuration. Space read grants cover whole repositories within the Space, even when a query selects one collection. The Kotlin reader trusts HTTPS and the resolved hosts for list data and does not verify a repository commit or record MAC.

Hosts enforce access, and an authorized app may copy what it can read. A public group board is readable by everyone. The SDK's personal policy check is a guardrail, not a substitute for provider trust. Verify moderation, safety, deletion, consent and compliance requirements before shipping sensitive use cases.
