# Testing StreamX

## Reproduce the build and unit tests

Run from the extracted project root with a JDK 17 and Android SDK Platform 37.0.

```sh
./gradlew :app:assembleStableDebug :app:testStableDebugUnitTest
```

The app’s unit tests include checks that validate a CloudStream package layout, reject a missing manifest and an invalid DEX header, and reject a cleartext package URL.

## Results

- `assembleStableDebug` and `testStableDebugUnitTest` completed successfully.
- All 22 unit tests passed. Navigation tests cover an interrupted spring reversing direction, overshoot and settling, and consistent spring position with 60, 90, and 120 Hz input intervals. Catalog merging and the four extension validation checks also passed.
- `apksigner verify` verified the debug APK. It contains ARM and x86 builds in both 32-bit and 64-bit variants and reports the label StreamX and application ID `app.streamx.android.debug`.
- Debug APK SHA-256 `24a3b35df8133df30e5b36069d5bdf8537f73d82313ab18e8c4e924f92f61f9e`.

## Additional checks

- Android resources compiled with SDK Build-Tools AAPT2. This included the app icon, splash, navigation, and localized strings.
- The five phone navigation destinations matched entries in the Android navigation graph.
- The loader checks a package’s enabled state and approved digest before it creates a class loader.
- Phisher’s published shortcut resolved to a version 1 manifest with one catalog and 88 entries at the time of testing. A published package matched its declared byte count and SHA-256 digest. Its manifest declared a plugin entry point and its DEX header matched the expected format. The bytecode was inspected as data during the original build.

## Rendering and timing checks

- A numerical geometry check sampled the dock notch at 304, 336, 380, and 408 dp widths. The raised circle had at least 2.6 dp of clearance from the notch. Phone layout testing is still open.
- A warmed JDK 17 microbenchmark measured the compiled spring integrator with a new destination every eight steps. Each rate used 500 batches of 2,048 steps.

| Simulated input | Median per spring step | 95th percentile per spring step |
| --- | ---: | ---: |
| 60 Hz | 22.4 ns | 29.1 ns |
| 90 Hz | 30.3 ns | 43.3 ns |
| 120 Hz | 22.4 ns | 38.5 ns |

The spring results were recorded for the same spring integrator in the Cinematic build and measure computation on the workspace CPU. Android GPU and full-frame timings, memory usage, power behavior, and refresh-rate selection require a device run. The emulator disk limit prevents that run in this workspace.

## Device test checklist

Use an Android device or emulator and a provider that supplies authorized test media.

1. Confirm startup and the Home, Discover, Search, Library, and Profile navigation. Test both gesture and three-button navigation.
2. Import a repository. Cancel installation and verify the provider is absent. Reinstall and approve it. Disable it and restart, then enable it again. Update to changed package bytes and verify StreamX prompts before loading them.
3. Load a category, apply available filters, and request the next page. Open a title, select an episode or source, and confirm source attribution.
4. Play authorized HLS, DASH, and MP4 samples. Exercise seeking, subtitles, track selection, picture-in-picture and rotation. Close the app and confirm that playback resumes at the saved position.
5. Verify watchlist, library, profile, and backup behavior across process restart.

On-device labeling, rendering performance, and provider install-to-home behavior remain unverified. The API 31 emulator could not start within the workspace’s disk limit. Build 73 (4.9.1-streamx.6) uses the original debug build’s application ID and signing certificate.

Grouped search previously shared dimensions initialized by Classic Home. Search now initializes the poster dimensions at view creation, and the row adapter recovers when bound before sizing has been initialized. On a phone, open Search directly from Cinematic Home and confirm that provider rows display poster cards without first visiting Classic Home.
