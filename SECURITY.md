# Security

Report issues privately to dev@pheise.de. Include the package version, platform and a synthetic reproduction. Never send tokens, passwords, private records or GPS traces.

This is a developer preview. Use OAuth for user-facing apps. The optional official browser OAuth peer and development tools currently depend on Zod 3. npm audit flags [GHSA-mrhx-c7xc-m3w5](https://github.com/advisories/GHSA-mrhx-c7xc-m3w5). There was no compatible upstream fix at release testing. Review dependency updates and exposure before deploying. The TypeScript core has no runtime dependencies.

Only allow trusted provider origins. Use per-account secure storage. Do not cache authentication responses or forward credentials across origins. Application passwords are limited development sessions and have no built-in refresh here. Review current [AT Protocol production guidance](https://atproto.com/guides/going-to-production) before enabling real data.

Hosts enforce access, and an authorized app may copy what it can read. A public group board is readable by everyone. The SDK's personal policy check is a guardrail, not a substitute for provider trust. Verify moderation, safety, deletion, consent and compliance requirements before shipping sensitive use cases.
