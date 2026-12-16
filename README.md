# Hey Genie

Android voice assistant and Wear OS companion.

## Voice connections

With a configured APIPlan proxy, the phone uses an encrypted, per-device application key and opens its voice
connection directly to the server. The watch is proxy-only and receives its own key from the paired phone over
the Wearable Data Layer. No service keys or signing credentials are included in this repository.
The speech native binary is not checked in: CI downloads the exact official sherpa-onnx v2.0.1 AAR and checks its SHA-256 before building. Both APKs package the third-party license texts as assets.

For compatibility, the phone also retains its legacy path: when no proxy key is configured it can securely
store a Mac-provided OpenAI credential and request short-lived realtime tickets. That legacy mode can depend
on the Mac. Proxy mode does not require the Mac for voice transport; agent forwarding and Mac-driven widgets
still do.

The production proxy address is pinned in the app and is visible in the source. Authentication is required.
Browser-device connections are separately scoped and cannot access voice credentials.

## GitHub builds

The `build` workflow builds signed phone and watch APKs first, verifies their certificates, versions and
permission baselines, then uploads the `genie-apks` artifact. Unit tests run afterwards in a separate job,
without signing secrets. A failed test does not withdraw an already-uploaded APK. The first cloud run is the
verification of the hosted environment; local tests are not proof of a successful GitHub build.

Only these repository secrets are needed by the build job:

- `GENIE_KEYSTORE_B64`: the release keystore, base64 encoded.
- `GENIE_STORE_PASSWORD`: the keystore password.
- `GENIE_KEY_PASSWORD`: the signing-key password.

Keys are provisioned outside source control. The build deletes decoded signing material after assembly and
fails if either APK's certificate differs from the pinned release identity.

Trigger and download without building locally:

```sh
gh workflow run build.yml --repo fire17/heygenie --ref main
gh run list --repo fire17/heygenie --workflow build.yml
gh run download RUN_ID --repo fire17/heygenie --name genie-apks --dir downloads
```

Private-checkout shipping scripts, personal chat comments, backups, local settings and credential files are
intentionally excluded from this publication. Runtime source and string literals are otherwise preserved.
Keep changes in the canonical app checkout and refresh this sanitized publication copy before pushing.

## Licensing

Third-party materials retain their respective licenses; see `THIRD_PARTY_NOTICES.md` and `licenses/`.
No additional open-source license grant for first-party application code is made by this publication.
