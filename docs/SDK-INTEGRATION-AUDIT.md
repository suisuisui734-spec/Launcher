# SDK integration audit

Date: 2026-12-20

## Decision

Use the upstream Amphora Android SDK as a third-party source dependency, with
the user's approval. Keep the Launcher app identity and CoreEngine runtime
separate from the upstream Amphora product.

Pinned upstream:
- Repository: https://github.com/amphora-dev/amphora
- Commit: `df61e99140e41682e1343a86806716572c8ac4ee`
- License: Apache-2.0
- SDK module: `:sdk`
- UI module required by SDK: `:ui`

The upstream README describes `:sdk` as an embeddable Android AAR. The source
module currently depends on `:ui`, AndroidX, Kotlin serialization, and
`org.tukaani:xz`. The upstream repository uses an included Gradle build
(`build-logic`) and a version catalog, so this is not yet a drop-in Maven
Central dependency. The reproducible initial integration should check out the
pinned upstream commit and include its `:sdk` and `:ui` Gradle projects.

## Verified SDK behavior

1. `AmphoraSdk.get(context)` constructs a singleton SDK instance.
2. The SDK loads `amphora/recipe.json` from its own assets.
3. `RuntimeManager` uses the recipe's fixed `RuntimeArtifact` for download,
   SHA-256 verification, extraction, and manifest checks.
4. The public API exposes runtime, game library, prefixes, settings, sessions,
   and logs.
5. The upstream sample recipe points to an Amphora Engine release. It must be
   replaced at build time with metadata generated from the CoreEngine runtime
   artifact; otherwise the app would install the wrong runtime.

Relevant upstream source files:
- `sdk/src/main/kotlin/app/amphora/sdk/AmphoraSdk.kt`
- `sdk/src/main/kotlin/app/amphora/sdk/engine/Recipe.kt`
- `sdk/src/main/kotlin/app/amphora/sdk/engine/RuntimeManager.kt`
- `sdk/src/main/kotlin/app/amphora/sdk/internal/engine/RuntimeInstaller.kt`
- `sdk/src/main/assets/amphora/recipe.json`

## CoreEngine runtime compatibility

The CoreEngine packaging script `scripts/runtime.sh` already emits
`amphora-runtime.json` and a `runtime.env` containing the runtime name,
archive name, SHA-256, compressed size, file count, and extracted byte count.
The archive layout is intentionally shaped for the Amphora SDK installer:
Wine loader, wineserver, FEX modules, DXVK, vkd3d-proton, graphics libraries,
fonts, and the runtime manifest.

This makes recipe adaptation plausible, but it is not proof of full runtime
compatibility. The SDK's `RuntimeInstaller` validates manifest format, name,
ABI, file/byte totals, and required paths. A CI compatibility gate must parse
the actual CoreEngine artifact and compare all those fields before packaging
the APK.

## Graphics blocker — Mali-G57

The upstream README says the verified Vulkan path is Mesa Turnip on Adreno
devices. CoreEngine's current Android packaging script stages
`lib/libvulkan_freedreno.so` as the Vulkan driver. That is a Qualcomm path,
not a Mali-G57 Vulkan driver.

Therefore:
- Never force-load Turnip on Mali.
- Do not claim Mali-G57 game compatibility from an APK build or runtime archive.
- A Mali-compatible graphics backend/fallback and device-level validation are
  required before marking Windows game launch as supported on the target device.

## Implementation sequence

1. Pin and fetch the upstream SDK source and license notices.
2. Add a controlled CoreEngine recipe-generation step from the actual
   CoreEngine `runtime.env` and archive.
3. Add CI checks for SDK manifest compatibility, SHA-256, ABI, required files,
   and recipe/runtime identity.
4. Implement the CoreEngine-branded launcher shell using only public SDK APIs.
5. Add graphics capability detection and a safe unsupported-GPU state; never
   route Mali through Turnip.
6. Build and test the APK. Physical game execution remains a separate gate.

## Current limitations

- No Android app source or Gradle build has been added to this repository yet.
- No APK has been built.
- No CoreEngine runtime has been installed through the SDK in this app.
- Mali-G57 graphics execution is not validated.
