# Security

Please report security problems privately, through [**Report a vulnerability**](https://github.com/SeanLMcCullough/local-wearable/security/advisories/new), not in a public issue. Only the newest release is supported.

Remove access tokens, ring MAC addresses and health readings from anything you share. The app's debug log already masks them.

## How releases are protected

- Releases are built and signed on the maintainer's computer. GitHub Actions never sees the signing key and can't publish anything.
- Actions only check pull requests, with a read-only token and no secrets. Outside contributors' runs wait for approval.
- Actions and the Gradle download are pinned to exact checksums.

**For maintainers:** building a pull request runs its code. Read changes to `.github/`, `.githooks/`, `scripts/`, Gradle files and dependencies first, let Actions do the first build, and never build one unread on the computer that holds the signing key.
