# Binary transparency

KabelWacht's releases are **publicly logged and independently verifiable**. Three
mechanisms work together so that nobody — including the maintainer or the hosting
platform — can silently hand you a modified build:

1. **Reproducible builds** — the same tagged source produces a byte-identical APK,
   so anyone can regenerate and compare ([how to verify](REPRODUCIBLE.md)).
2. **Provenance attestations in a public transparency log** — CI records every
   released APK, checksum file, and the F-Droid repository's signed index in the
   [Sigstore](https://www.sigstore.dev/) transparency log (Rekor), bound to the
   exact GitHub Actions run, commit, and repository that produced it. An artifact
   that is not in the log was not built by our CI. Logging the *index* also makes
   split-view attacks (serving different users different repository contents)
   detectable.
3. **A serving copy that is checked against the log**: the published repository
   lives on the
   [`fdroid-repo`](https://github.com/muelli/KabelWacht/tree/fdroid-repo) git
   branch. This branch is **not** an append-only history: to keep the repository
   small, every publish rebuilds it from scratch (an orphan commit holding only the
   latest 5 stable and 2 `-rc` APKs plus the signed index) and force-pushes it. The
   append-only record is the Sigstore log from point 2, which keeps an entry for
   every APK and index ever published even after the branch has dropped the file.
   The branch is only compared with the live site and the log, never trusted as
   history.

A scheduled [transparency monitor](../.github/workflows/transparency-monitor.yml)
re-checks the live repository daily and raises a public alarm on any mismatch.

## Verify an APK yourself

With the [GitHub CLI](https://cli.github.com/) (any authenticated account):

```bash
gh attestation verify kabelwacht-<versionCode>.apk --repo muelli/KabelWacht
```

This confirms the file's digest is in the transparency log and shows exactly which
workflow run and commit built it.

## Verify the live repository (what your F-Droid client sees)

```bash
scripts/verify-transparency.sh
```

This fetches the live index and latest APK from
`https://muelli.github.io/KabelWacht/fdroid/repo`, checks both against the
transparency log, compares the index with the tip of the `fdroid-repo` branch (the
serving copy, not a history), and checks the signing certificate. Run it from anywhere: the more independent vantage points,
the stronger the guarantee.

## Pin the signing certificate

All published APKs are signed by a certificate with this SHA-256 digest:

```
8f02760a5c600a686c7ff452521c7a4be9f8ced922cdc7f9fc639b068625c289
```

Check it on any APK with `apksigner verify --print-certs <apk>`, or on-device
with a verifier app such as
[AppVerifier](https://github.com/soupslurpr/AppVerifier). The F-Droid client also
pins this automatically once the repository is added (the repository fingerprint
covers the index signing key; the certificate above covers the APKs).

## Threat model, honestly

| Attack | Caught by |
| --- | --- |
| Modified APK on the web server / CDN | attestation check (monitor or any user) |
| Split view: different index for different users | index attestation in Rekor, plus the live-vs-branch comparison |
| Rewriting already-published history | Rekor's append-only log. The `fdroid-repo` branch is rewritten by design on every publish and is *not* protected against force-pushes, so it proves nothing about history; a rewrite that drops or alters an artifact still cannot remove its attestation from the log |
| Signing key stolen and used outside CI | artifact exists but has no attestation |
| **Compromised CI producing a malicious build** | **not caught by transparency** — this is what reproducible builds are for: rebuild from source and compare |
| Malicious source code | none of the above — source review is the only defence |
