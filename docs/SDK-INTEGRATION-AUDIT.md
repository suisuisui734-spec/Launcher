# SDK integration audit

Date: 2026-12-20

## Decision and pinned dependency

The user approved using the Amphora Android SDK as an Apache-2.0 third-party dependency. The Launcher repository remains a separate CoreEngine application.

- Upstream: https://github.com/amphora-build/amphora
- Immutable source pin: 58899d9e87032462346dccfdf8b8984cffacbc69
- License: Apache-2.0
- Modules consumed: :sdk, :core, and :ui through the upstream Gradle project
- App module: this repository's app/

The current upstream SDK is not a simple standalone Maven Central dependency. Its SDK uses a Rust :core module (UniFFI + libamphora_core.so), :ui, Gradle convention plugins, and the upstream version catalog. CI therefore checks out the exact upstream commit and builds the CoreEngine app module in that pinned Gradle workspace. No Amphora fork or floating branch dependency is used.

## Implemented host integration

The app calls the SDK's public API:

- AmphoraSdk.get(applicationContext)
- sdk.runtime.install() and sdk.runtime.state
- sdk.library.add(File(exePath))
- sdk.sessions.launch(LaunchTarget.Play(game), LaunchPresentation(hostActivity))
- sdk.sessions.end()

The SDK owns the runtime installer, Wine process, game window/session, and input/audio integration. The app does not reimplement those internals.

## Runtime is bundled into the APK

The upstream SDK supports side-loading a runtime archive named exactly <runtime-name>.tar.xz from the app's external files directory. The build script validates CoreEngine's archive and copies it into the app's assets using the name from runtime.env. On install, the app copies that asset to getExternalFilesDir(null), then invokes sdk.runtime.install(). The SDK's normal runtime install path performs checksum, manifest, and extraction verification; the app does not bypass the SDK installer.

This makes the first runtime installation offline after the APK has been built. The archive adds approximately 84 MiB to the APK. The build itself still downloads the runtime-latest release assets.

## CoreEngine recipe injection and validation

The upstream SDK loads amphora/recipe.json from its assets. Its runtime artifact is fixed by that recipe, so leaving the upstream recipe unchanged would install the wrong runtime.

scripts/prepare_runtime_recipe.py now:
1. Reads CoreEngine's released runtime.env.
2. Verifies the downloaded archive SHA-256 and compressed size.
3. Reads the root amphora-runtime.json from the tar.xz archive.
4. Verifies target, ABI, runtime name, regular-file count, and extracted byte count against both the manifest and runtime.env.
5. Checks the Wine loader, wineserver, and non-Adreno Vulkan wrapper paths.
6. Rewrites the SDK recipe to point at the CoreEngine runtime and clears upstream per-game fixes that have not been validated against this runtime.
7. Copies the validated archive into the launcher app assets under the SDK-required filename.

The recipe keeps the upstream Wine Mono add-on pin. Components are derived from the runtime manifest and known CoreEngine audio packaging.

## CI integration

.github/workflows/android-apk.yml checks out this repository and the pinned Amphora source, installs Java 21, Android API 37 / NDK r29, and Rust 1.100.1, then attaches app/ as a :launcher module in the upstream Gradle workspace. It builds :launcher:assembleDebug and uploads the APK as a 14-day Actions artifact.

The workflow requires these public assets to exist in CoreEngine's runtime-latest release:
- coreengine-runtime.tar.xz
- runtime.env

The rolling runtime release now publishes automatically after a successful build or an update to its publishing workflow. A successful Launcher workflow run is the APK build proof. No APK build result is claimed before Actions completes.

## Graphics and device validation gate

The runtime contains Turnip/Freedreno and a non-Adreno Vulkan wrapper. The recipe-generation script rejects a runtime that lacks the wrapper, preventing a Turnip-only package from being presented as a Mali-targeted build.

This structural check does not establish Vulkan correctness on Mali-G57. The following are still required before claiming game compatibility:
- verify the SDK's non-Adreno driver routing selects the wrapper on Mali-G57;
- install and launch on the target physical device;
- verify first-frame presentation, touch/gamepad input, audio, suspend/resume, and clean session exit;
- run at least one real Windows game from the target device.

## Current status

Implemented in source:
- Android host module and public SDK API calls.
- Pinned upstream SDK source integration in CI.
- CoreEngine runtime recipe generation and archive integrity checks.
- Offline runtime archive bundling in APK assets and SDK sideload installation path.
- Debug APK build workflow.

Not yet evidenced:
- successful CI APK build;
- physical Mali-G57 Vulkan/session validation;
- real Windows game launch on the target device.

Do not describe the APK as game-capable until those validation gates pass.
