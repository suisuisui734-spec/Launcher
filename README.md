# Launcher

Android application host for the independently maintained CoreEngine ARM64 runtime.

- App repository: this repository
- Runtime source/build: https://github.com/suisuisui734-spec/CoreEngine
- Android host SDK: https://github.com/amphora-build/amphora, used as an Apache-2.0 third-party dependency

## Implemented in this repository

- Android application module (app/) as the Launcher application; CoreEngine is a separately maintained runtime.
- CoreEngine runtime archive embedded directly in the APK assets.
- Offline first-install path: the app copies the bundled archive to its app files directory and lets the SDK verify and install it.
- Game executable registration through the SDK library API.
- Game session launch/end through the SDK session API.
- Runtime recipe generation from the CoreEngine release metadata.
- CI validation of the runtime archive checksum, manifest, ABI, file totals, loader, wineserver, and non-Adreno Vulkan wrapper before APK packaging.

The runtime archive adds about 84 MiB to the APK before app code/resources. The build checks out Amphora at immutable commit 58899d9e87032462346dccfdf8b8984cffacbc69 (https://github.com/amphora-build/amphora/commit/58899d9e87032462346dccfdf8b8984cffacbc69) and attaches this app module to its Gradle build. No Amphora fork or floating branch dependency is used.

## Build pipeline

Run Actions → CoreEngine Android APK → Run workflow.

The build requires the public rolling release assets from CoreEngine runtime-latest (https://github.com/suisuisui734-spec/CoreEngine/releases/tag/runtime-latest):

- coreengine-runtime.tar.xz
- runtime.env

CI verifies the archive, injects the CoreEngine recipe, and copies the exact runtime archive into app/src/main/assets under the SDK's expected runtime filename. The resulting debug APK contains the runtime and does not need to download it on first installation. The APK is uploaded as the launcher-sdk-debug workflow artifact (14-day retention). No signing key or public app release is created by this workflow.

## Important compatibility status

The runtime currently includes a Qualcomm Turnip driver and a non-Adreno Vulkan wrapper. The build pipeline refuses to package a runtime without that wrapper, but this is only a structural check—not proof that Mali-G57 graphics work. Mali-G57 game execution, physical-device session launch, audio, controls, and real game compatibility remain unverified.

The app requests Android's all-files access because the current SDK library accepts a Windows executable path. Grant it only if you understand and want that access. The app does not bundle game files.

## Third-party licensing

The SDK source and its required modules remain under Apache-2.0. See THIRD_PARTY_NOTICES.md. CoreEngine Launcher does not claim Amphora's trademarks or ownership of upstream code.
