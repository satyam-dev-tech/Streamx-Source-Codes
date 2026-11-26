# StreamX

Beyond Entertainment.

StreamX is a Kotlin Android streaming app derived from CloudStream v4.9.1. It uses CloudStream’s provider API, extension runtime, search, title and episode screens, Media3 player, local library, and profile settings. The StreamX phone interface includes a stacked poster carousel, artwork-driven ambient colors, a solid phone dock, and multi-provider discovery.

## Set up the Android Studio project

1. Open this directory in Android Studio with Android Gradle Plugin 9.1 support.
2. Install a JDK 17 and Android SDK Platform 37.0, Android SDK Build-Tools, and Platform-Tools in SDK Manager. StreamX runs on Android 6.0 and newer.
3. Use the included Gradle wrapper. Dependency resolution requires Google Maven, Maven Central, Gradle Plugin Portal, and JitPack.
4. Select the `stableDebug` build variant. From the command line:

   ```sh
   ./gradlew :app:assembleStableDebug :app:testStableDebugUnitTest
   ```

   The debug APK is generated under `app/build/outputs/apk/stable/debug/`. No private API keys are needed for the build. Optional account services may require their own credentials.

## Import a repository

1. Open **Profile → Extensions** and choose **Add repository**.
2. Paste the publisher’s CloudStream repository URL. The repository manifest contains `pluginLists`, which link to catalogs of available `.cs3` extensions.
3. StreamX opens the imported repository's extension list automatically. Refresh the repository when you want to check for changes. Open an extension to inspect its publisher, package version, language and status. Install only extensions that supply content you’re authorized to access.
4. Select the download control. Review the app permissions disclosed in the approval dialog, the package URL and the SHA-256 digest. Choose **Approve and run** to finish installation.
5. Use the installed extension’s information dialog to disable or enable it, or use the delete control to uninstall it. Use **Update plugins** in the extension manager to check installed versions. Replacement package bytes require a fresh approval.

Phisher publishes a CloudStream repository shortcut in its README. Its packages use the CloudStream extension interfaces. Runtime behavior varies by provider and version. Use individually authorized sources. [Phisher repository documentation](https://github.com/phisher98/cloudstream-extensions-phisher)

## Navigation and playback

- **Home** combines compatible enabled providers’ homepage categories and refreshes after extension changes. The featured carousel advances every five seconds while visible and idle. It pauses during swipes, search, watchlist changes, and backgrounding. Provider filters persist. Cached catalogs appear while StreamX refreshes, for eligible providers and matching package versions. Search-only providers remain available in Search. Use **Options → Classic Home** to access the previous Home tools on phones.
- **Discover** shows the installed providers that expose categories for movies or television. Use the category, provider, year, and rating controls where the provider returns enough metadata. **Load more** appears when the provider advertises another page.
- **Search** uses CloudStream’s provider search and suggestions. The title screen shows details and related titles supplied by the provider. TV titles can expose seasons and episodes.
- **Library** uses CloudStream’s local profiles and playback persistence. **Profile** also opens settings, downloads, and extension management.
- The **Media3 player** reuses CloudStream playback controls, progress tracking, and supported audio and subtitle selection. Source format and track availability depend on what the provider returns.

## Extension model and trust

CloudStream repositories publish a manifest and plugin lists. Packages have a `manifest.json` and Android DEX code. CloudStream’s runtime reads the manifest with a `PathClassLoader` and invokes the package’s plugin entry point, which can register `MainAPI` providers, extractors, and player actions. StreamX keeps the original Kotlin package names and interfaces so compiled extensions can still link to them. Its separate Android application ID is `app.streamx.android`.

StreamX stages HTTPS downloads, checks repository digests when supplied, verifies the archive layout, caps the package size, and requires confirmation before registering a new package digest. Approval is local to the installation. Startup rejects unapproved, changed, or disabled packages. The publisher’s repository controls its published digest. A digest provides integrity checking while users decide whether they trust that publisher. Third-party bytecode runs in the app process with access to its permissions, data and network. Prefer publishers you trust.

## Technical limitations

- StreamX preserves the upstream `app`, `library`, `shared`, `desktopApp`, and `docs` modules and CloudStream’s local persistence. The brief’s feature-by-feature Gradle split, Room migration, Hilt wiring, and Retrofit client are outside this implementation.
- Discovery relies on provider metadata and category names. Genre, language, upcoming releases, global trending, and recommendations vary by provider. StreamX does not ship a separate metadata catalog.
- The phone dock has a raised Search button and five labeled destinations. Tapping a different destination moves the selection marker beneath the active label. The dock is drawn with a cached solid shape and has no drag gesture or backdrop processing.
- The Home header has an expanding provider-search field. Featured posters share an element with the phone details backdrop when motion is enabled and the transition is supported. Details use a sampled artwork tint and the existing playback, cast and related-title views.
- **Home → Options → Reduce motion** disables carousel auto-advance, StreamX parallax, the animated dock marker, and the featured poster shared transition. Most secondary screens continue to use the shared surface style. Live refraction on every control and end-to-end Android frame timing remain open.
- The compatibility layer runs approved extensions in-process. It retains CloudStream’s existing failure handling. In-process execution cannot contain malicious extensions or prevent every provider crash.
- Verification status and remaining device tests are recorded in `TESTING.md`.

## License

Based on CloudStream v4.9.1, commit `c92e0cf02eda0429fbb4b2fcea4b528cb65aa9fb`. StreamX modifications are distributed with corresponding source under GPL-3.0. See `LICENSE`, `NOTICE.md`, and the preserved upstream README. [CloudStream v4.9.1 source](https://github.com/recloudstream/cloudstream/tree/v4.9.1)
