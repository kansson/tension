# Tension contributor guidance

- Android only. Keep Expo Router route files in `src/app/` and screens in `src/screens/`.
- Keep the app simple: the trainer screen and Settings. While the resistance is on, the trainer
  screen shows the set's reps in place of its controls (`Fade`). No accounts, servers or sync, and
  nothing is kept between connections.
- Build screens from `src/ui`, not from raw Expo UI. Add a named primitive when something is
  missing; screens must not name a Material Symbol or a colour role directly. New glyphs go in
  `src/ui/glyphs.ts`.
- Use Expo UI's Jetpack Compose components wherever one applies. Missing Material 3 pieces go in
  the focused Compose bridge `modules/android-components`, never as React Native look-alikes.
  The native Scaffold and the bridge's other views resolve slots once: keep their slots mounted.
  Every bottom sheet is `Sheet` from `src/ui/sheets.tsx`, on the native `ModalSheet`; never use
  Expo UI's ModalBottomSheet.
  Expo UI pitfalls seen on device: toggling `enabled` on an icon button inside an app bar slot
  removes it (guard the handler instead), and Compose reads a `ListItem`'s slots once (`Group` and
  `Notice` key rows by the slots they have).
- Android colour roles follow Material 3: screens on `surface`, containers on
  `surfaceContainerHigh`, sheets on the default `surfaceContainerLow`, text `onSurface` and
  `onSurfaceVariant`. Colour always comes from the dynamic palette; it is not a setting. Phones
  without one (before Android 12) take the brand seed in `src/settings/theme.ts`; `Host` and
  `rootBackgroundColor` both use `seedColor` (`src/lib/app-palette.ts`).
- The app opens on Android's splash screen through `expo-splash-screen`, held until the first
  screen has drawn and then faded out: the dumbbell turning and growing into place
  (`assets/images/splash-icon.xml`, an animated vector written by `scripts/generate-icons.ts` from
  `assets/icon.svg`) on the system's `surface` (`withSplashSurface`). Change the icon in the SVG
  and run `vp run icons:generate`; never edit the generated files.
- Stack screens open and close with Android 17's activity transitions (`config/android-transitions`,
  installed over react-native-screens' `default` by `withAndroidStackTransitions`), started once
  the new screen has drawn (`StackEnter.kt`) with the system's edge extension (`StackEdges.kt`).
  A back swipe runs the system's cross-activity predictive back between screens (`StackBack.kt`),
  and at the root the system owns Back (`SystemBack`, `Back.kt`). `Back.kt` reflects on
  `ReactActivity`, pinned to React Native 0.88.1: retest predictive back before changing React
  Native or react-native-screens. App bar Back goes through `navigateBack()`, and `Screen` keeps
  its last frame through the exit transition (`ScreenFreeze.kt`), letting go of its removal when a
  back swipe commits (`onNativeDismissal`). App bars are rebuilt each time their screen's view is
  attached again (`rememberAttachCount` in `Scaffold.kt`): keep it, or a bar left collapsed stays
  stuck when its screen comes back.
- A theme chosen in Settings crossfades the whole window (`changeTheme`, `WindowCrossfade.kt`): a
  picture of the old screen fades once the root layout has committed the new colours
  (`revealWindow`). The focused screen's `Host` takes a new appearance as a prop and keeps its
  Compose tree, and with it the scroll position; Hosts out of sight are recreated in it.
- Settings → Licenses reads `src/settings/licenses.json`; run
  `vp run licenses:generate` after changing dependencies, and update its `nativeLibraries` when
  a module's Android dependencies change.
- The trainer connection and the floating controls live in `modules/trainer`, in a foreground
  service, because JS pauses while another app is in front. Keep BLE, the protocol, the session and
  the overlay there: `Trainer.kt` is the single owner of the connection, shared by the app, the
  overlay and the Quick Settings tile. JS only sends intents (`setMode`, `setWeight`,
  `setRunning`) and shows the state.
- `docs/PROTOCOL.md` is the protocol spec. Keep it, `Protocol.kt` and `ProtocolTest.kt` in step;
  add frames captured from the device to the tests, and record new findings in the spec.
- Never change mode while the resistance is on: release it (`05 02`), set the mode, then re-engage
  (`CommandQueue`). Release the resistance before disconnecting, and never engage it while the
  trainer reports an error.
- One trainer is saved at a time (`TrainerWake.kt`), by linking it as a companion device, the one
  way Android lets the app start the trainer's service and open from the background. A saved
  trainer is connected to as it turns on; what opens with that is a separate choice
  (`OpenOnConnect`: nothing, the app, or the floating controls, whole or minimised). A connection
  the user ended must not bring the trainer back (`letGo`). Saving is offered once for each new
  trainer (`trainerToOffer`), and always from Settings.
- Each permission is asked for where it is first needed, never together: Bluetooth on Connect,
  notifications where the floating controls or a saved trainer are set up, and Display over other
  apps behind a dialog that says what to turn on (`OverlayPermissionDialog`), since only Android's
  settings can give it. Settings → Permissions shows all three.
- A snackbar belongs to the screen that said it (`useFeedback`, by route key): it is dropped when
  that screen is left and never shows on another. A row that comes and goes folds away in place
  (`hidden`), and a row that turns into another keeps its card while its icon and text fade over
  (`contentKey`); never fade or swap a whole card.
- The rep sound is the trainer's own setting (`Trainer.setRepSound`), kept natively between app
  starts and played natively, so it sounds while another app is in front.
- Overlay, notification and tile text are Android string resources in `modules/trainer`
  (`values`, `values-sv`), not Lingui. Translate both.
- The app updates itself from GitHub releases (`src/updates`, `modules/app-updates`): only the
  production package does, and `.github/workflows/release.yml` publishes one APK per ABI plus
  `update.json`. Keep the APK names (`tension-<version>-<abi>.apk`) and `update.json` in step with
  `src/updates/update-release.ts`.
- Parse every native and network response at its boundary with zod, and re-validate stored JSON
  when reading it (`src/settings/preferences.ts`).
- Keep app identity in `config/app-identity.ts`. Never reuse another project's signing or store
  identifiers.
- Add user-facing strings through Lingui with translator comments. Extract, translate Swedish and
  compile before checking; compiled catalogs stay ignored.
- Pin exact dependency versions in `package.json`. Only releases at least three days old are
  installed (`minimumReleaseAge`); a younger one goes in `minimumReleaseAgeExclude` with its exact
  version and a dated reason. Keep Expo packages on the SDK's compatible set
  (`vp exec expo install --check`). What a dependency may do beyond being installed, such as run a
  build script, is decided in `pnpm-workspace.yaml` (`allowBuilds`, `permissions`).
- Workflows use only actions pinned to a full commit SHA with the version in a comment; the
  repository allows only GitHub's own actions, `voidzero-dev/setup-vp` and
  `gradle/actions/setup-gradle`. CI's `Check` job is the required status check on `main`.
- `docs/releases.md` covers signing, channels and the release secrets; keep it current.
- No EAS, Expo cloud services or over-the-air updates. Release builds are signed with the owner's
  key from `~/.gradle/gradle.properties` (`TENSION_UPLOAD_*`) or the release workflow's secrets; a
  production release refuses the debug key. Never commit keystores or their passwords.
- Native dependency or module changes need a rebuild. Do not edit the generated `android/` folder;
  use config plugins and `modules/`.
- Every change to what the app shows ends with screenshots in the reply, embedded as images: one
  for each state the change has (such as before and after, empty and filled, a dialog open, an
  error), cropped to what changed, with a line beside each saying what it shows. Keep it short, and
  say what could not be shown and why. Use the simulated trainer for states that need a trainer.
- Run everything through Vite+ (`vp`), never the package manager directly: `vp run <task>`,
  `vp install`, `vp add`, `vp exec`, `vp test`. The repository's tasks (`check`, `lint`) are in
  `vite.config.ts` (`run.tasks`); the app's scripts stay in `package.json` and run the same way.
- Run `vp run check` (it auto-fixes) and `vp run export` before considering work complete.
  After native changes, also run `vp run test:android` (needs `generate` and JDK 17).
  Report native build and device verification separately; static checks do not establish UI or
  Bluetooth behaviour.
