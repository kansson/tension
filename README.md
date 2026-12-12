# Tension

An Android remote for the VT Fit P1 MAX / P1 Plus cable trainer. It connects over Bluetooth LE and
sets the three things that matter mid-workout: the resistance mode, the weight, and whether the
resistance is on. The same controls float over other apps, so a workout video or a timer can stay
in front. Nothing else: no account, no server, no sync.

The trainer's Bluetooth protocol was reverse engineered from the VT Fit app and tested on a P1 MAX;
[docs/PROTOCOL.md](docs/PROTOCOL.md) describes it.

## What it does

- **Connects to your trainer.** Connect searches for the trainer and keeps the connection in a
  foreground service, so it survives another app coming to the front. Disconnecting always releases
  the resistance first.
- **Sets the mode, the weight and the resistance.** Standard, Eccentric, Chain or Speed; the weight
  with − and +, or typed, for each cable or for both together; and one large Start/Stop button.
  The trainer's own errors (overheating, the rope) are shown as they arrive.
- **Floats over other apps** with _Floating controls_: a small window with the same controls that
  can be dragged, and minimised to a bubble showing the weight. A Quick Settings tile shows and
  hides it without opening the app.
- **Counts reps.** While the resistance is on, the controls give way to the set under way: its
  count, and a meter for each handle that follows the cable. A rep counts once the handle is back
  where it started, whichever way the cable goes, as for a squat started standing; small moves
  while adjusting don't count. Each rep can chime and say its count.
  A set ends when the resistance goes off, or with _New set_ beside the count; sets finished since
  connecting are listed under _Earlier sets_, and nothing is kept between connections.
- **Connects by itself** to one saved trainer (Android 12 and later): Android watches for the
  trainer, linked once as a companion device, and the app connects as it turns on. Settings chooses
  what opens with that: nothing, the app, or the floating controls, whole or minimised. Saving is
  offered the first time a trainer connects, and the trainer can be forgotten in Settings.
- **Settings**: the saved trainer, what each permission allows, the theme (system, light or dark),
  the app's language (Android 13 and later), updates, the version and the open-source licences.
  Colours follow the wallpaper on Android 12 and later.
- **Updates itself** from this repository's releases, on a Stable or Nightly channel.

English and Swedish.

## Getting started

You need [Vite+](https://viteplus.dev) (`vp`), Node.js (the version in `.node-version`), pnpm (the
version in `package.json`'s `packageManager`), JDK 17 and the Android SDK from Android Studio.

```sh
vp install --frozen-lockfile
vp run android   # builds the development app and installs it on the connected phone
vp run start     # Metro alone, once the development app is installed
```

Installing also sets up a staged pre-commit check; it does not replace `vp run check`.

Expo Go cannot run Tension: it has native modules of its own. Bluetooth needs a real phone; the
emulator has no Bluetooth radio. Without a trainer at hand, a development build can connect to a
simulated one (Settings → Developer). `android/` is generated and ignored: after changing native
modules, config plugins or native dependencies, run `vp run generate` and build again.

## Developing

```sh
vp run check          # the gate: formats, lints, type-checks and runs the tests
vp run export         # bundles the app's JavaScript, to confirm it builds
vp run test:android   # the trainer module's JVM tests (after generate; needs JDK 17)
vp run i18n:extract   # collects new strings; translate them in src/locales/sv
vp run licenses:generate  # after changing dependencies
vp run icons:generate     # after editing assets/icon.svg: the icons and the splash
```

Every command goes through Vite+: the repository's tasks are in `vite.config.ts` (`run.tasks`), the
app's scripts in `package.json`, both run as `vp run <name>`, and `vp install`, `vp add` and
`vp exec` stand in for the package manager.

Formatting uses single quotes and no semicolons, and lint runs type-aware with the pinned anti-slop
rules in `tools/oxlint/anti-slop`. No dependency younger than three days is installed
(`minimumReleaseAge` in `pnpm-workspace.yaml`). [AGENTS.md](AGENTS.md) lists the conventions and
[PRODUCT.md](PRODUCT.md) describes the product.

| Location                     | Responsibility                                                          |
| ---------------------------- | ----------------------------------------------------------------------- |
| `src/app/`                   | Expo Router routes, each forwarding to a screen in `src/screens/`       |
| `src/ui/`                    | The app's building blocks on Expo UI's Jetpack Compose components       |
| `src/trainer/`               | The trainer's state, parsed with zod at the boundary, and weight maths  |
| `src/settings/`, `src/i18n/` | Preferences, theme and licences; English and Swedish                    |
| `src/updates/`               | The self-updater                                                        |
| `modules/trainer`            | Bluetooth, the protocol, the session, the service and floating controls |
| `modules/android-components` | Material 3 pieces Expo UI lacks, stack transitions and predictive back  |
| `modules/app-updates`        | Downloads, verifies and installs updates                                |

## Releases

Releases are built by GitHub Actions and the app updates itself from them. Push a `v` tag to
release a commit; `main` becomes a nightly once a day when the app changed, or at once from
Actions → Release → Run workflow. [docs/releases.md](docs/releases.md) covers signing.

The app comes in three variants, chosen with `APP_VARIANT` (`config/app-identity.ts`), which
install side by side:

| Variant     | App name        | Package                     | Link scheme          |
| ----------- | --------------- | --------------------------- | -------------------- |
| development | Tension Dev     | app.tension.android.dev     | `tension-dev://`     |
| preview     | Tension Preview | app.tension.android.preview | `tension-preview://` |
| production  | Tension         | app.tension.android         | `tension://`         |

## Licence

MIT; see [LICENSE](LICENSE).
