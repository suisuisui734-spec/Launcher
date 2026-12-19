# CoreEngine Launcher

Android host application for the independently maintained CoreEngine runtime.

This repository is the application layer; the runtime build remains in
[CoreEngine](https://github.com/suisuisui734-spec/CoreEngine).

## Current status

This repository is being initialized. No APK is published yet.

The host integration uses the Apache-2.0 Amphora Android SDK as a third-party
starting point, pinned to upstream commit
[df61e99140e41682e1343a86806716572c8ac4ee](https://github.com/amphora-dev/amphora/commit/df61e99140e41682e1343a86806716572c8ac4ee).
The upstream SDK provides runtime installation/verification, game library,
prefixes, settings, sessions, display, audio, and gamepad integration.

CoreEngine branding and app-specific code remain maintained here. Upstream
copyright and license notices must be retained for all SDK-derived files.

## Integration requirements

- Use the CoreEngine runtime artifact and its generated manifest; never silently
  install the Amphora runtime pinned by the upstream sample recipe.
- Verify archive SHA-256, runtime manifest, file count, byte count, ABI, and
  required runtime paths before exposing the runtime as installed.
- Do not force Turnip on Mali devices. CoreEngine's current runtime contains a
  Qualcomm/Adreno Turnip driver; Mali-G57 graphics support is not yet validated.
- Do not label a build as game-capable until the host, runtime, graphics path,
  and a real device session have all passed verification.

## Build status

The Android host project and CI build are not yet complete. See
[SDK integration audit](docs/SDK-INTEGRATION-AUDIT.md) for verified findings
and the remaining integration gates.
