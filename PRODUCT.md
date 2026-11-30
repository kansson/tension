# Product

## Platform

android

## Users

One person: the owner, training at home on their own VT Fit cable trainer, phone on a stand or the
floor nearby, hands often busy with the handles. No one else uses the app or the trainer.

## Product Purpose

Tension is a remote for the trainer: it sets the resistance mode and the weight and turns the
resistance on and off, without the trainer maker's app or account. Success is: open the app,
connect, set the weight and start, then change it between sets without leaving the video or timer
that is in front.

## Positioning

A replacement for the vendor app (VT Fit) that does one thing: it drives the trainer locally over
Bluetooth. No account, no cloud, no workout history; a set is shown while it happens and forgotten
when the trainer disconnects.

## Operating Context

- Used mid-workout, between sets, often at arm's length and with one hand.
- Another app is usually in front, such as a workout video or a timer; the floating controls and
  the Quick Settings tile are how the trainer is reached then.
- The trainer pulls against a person: stopping must always work, and nothing may engage the
  resistance by surprise.
- Installed from the owner's GitHub releases; the app updates itself.

## Capabilities and Constraints

- Android only, Expo with Jetpack Compose through Expo UI and a local Material 3 bridge.
- Two screens: the trainer, which shows the reps of the set under way while the resistance is on,
  and Settings (the saved trainer, permissions, theme, language, updates, version, licences).
  Colour always follows the wallpaper; it is not a setting.
- Drives the VT Fit P1 MAX and P1 Plus (`docs/PROTOCOL.md`); kilograms or pounds as the trainer
  reports them, for each cable or in total.
- The connection, the protocol and the floating controls are native, in a foreground service, so
  they keep working while another app is in front.
- English and Swedish.
- No accounts, servers, sync, analytics or over-the-air updates.

## Brand Commitments

- The name is Tension. Launcher mark: a dumbbell on dark slate `#1f2a33` (`assets/icon.svg`);
  dynamic colour always, with the brand seed `#4a6478` only on phones without it.
- Same house style as the owner’s other Android apps: plain Material 3, dynamic
  colour from the wallpaper by default.
- Voice: short, plain, second person; tells you what to do next.

## Evidence on Hand

The protocol was tested on a P1 MAX, and `ProtocolTest.kt` keeps frames captured from it. No store
listing or users beyond the owner.

## Product Principles

1. Stopping always works: release goes out before anything else, from the app, the floating
   controls and the notification alike.
2. Operable at arm's length: large targets and a weight that reads from where the handles are.
3. Stay out of the way: the workout is in another app, and the controls float over it.
4. Show what the trainer says: the state on screen is the trainer's, confirmed by its live data.
5. Say what to do next: every problem state names the one action that fixes it.

## Accessibility & Inclusion

Material 3 and Android defaults: system font scale, TalkBack, sufficient contrast in both themes.
No additional standard.
