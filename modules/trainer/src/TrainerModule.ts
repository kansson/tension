import { NativeModule, requireNativeModule } from 'expo'

/** The state as `TrainerState.toMap()` sends it. Validate it with `parseTrainerState` before use. */
export type NativeTrainerState = {
  connection: string
  problem: string | null
  deviceName: string | null
  address: string | null
  running: boolean
  mode: string
  weight: number
  minWeight: number
  maxWeight: number
  unit: string
  fault: number
  overlay: boolean
  weightView: string
  repSound: boolean
  repSoundLevel: string
  simulated: boolean
}

type NativeHandleProgress = {
  reps: number
  position: number
  lastRep: number
}

/** The set as `WorkoutState.toMap()` sends it. Validate it with `parseWorkout` before use. */
export type NativeWorkout = {
  reps: number
  left: NativeHandleProgress
  right: NativeHandleProgress
}

type NativeSetRecord = {
  reps: number
  left: number
  right: number
  mode: string
  weight: number
  unit: string
  startedAt: number
  endedAt: number
}

/** The sets finished since connecting. Validate it with `parseHistory` before use. */
export type NativeHistory = {
  sets: NativeSetRecord[]
}

/** The saved trainer as `WakeState.toMap()` sends it. Validate it with `parseSaved` before use. */
export type NativeSaved = {
  supported: boolean
  trainer: { address: string; name: string } | null
  open: string
  declined: string | null
}

type TrainerEvents = {
  onStateChange: (state: NativeTrainerState) => void
  onWorkoutChange: (workout: NativeWorkout) => void
  onHistoryChange: (history: NativeHistory) => void
  onSavedChange: (saved: NativeSaved) => void
}

declare class TrainerNativeModule extends NativeModule<TrainerEvents> {
  getState(): NativeTrainerState
  getWorkout(): NativeWorkout
  getHistory(): NativeHistory
  /** The one saved trainer, and what opens as the app connects to it by itself. */
  getSaved(): NativeSaved
  /**
   * Saves the connected trainer in place of any saved before, so the app connects to it by itself
   * as it turns on. Android confirms it in its own dialog, for which the app lets go of the trainer and
   * connects again after: `saved`, `notSaved`, `busy` or `unavailable`. Validate it with
   * `parseSaveResult`.
   */
  saveTrainer(): Promise<string>
  /** Remembers that the trainer at `address` is not to be saved, so it is not offered again. */
  declineTrainer(address: string): void
  /**
   * Chooses what opens as the app connects to the saved trainer by itself: `off`, `app`,
   * `controls` or `minimised`.
   */
  setOpenOnConnect(open: string): void
  forgetTrainer(): void
  hasPermissions(): boolean
  /** Asks for the Bluetooth permissions alone; true once they are allowed. */
  requestPermissions(): Promise<boolean>
  hasNotifications(): boolean
  /**
   * Asks for notifications, which carry the trainer's connection while the app is not in front;
   * true once they are allowed. Optional: the trainer connects without them.
   */
  requestNotifications(): Promise<boolean>
  openNotificationSettings(): void
  canDrawOverlays(): boolean
  openOverlaySettings(): void
  openAppSettings(): void
  /** Whether Android has a language setting for each app (Android 13 and later). */
  canChooseLanguage(): boolean
  openLanguageSettings(): void
  requestBluetooth(): void
  connect(): void
  disconnect(): void
  /** False when a permission is still missing. */
  showOverlay(): boolean
  hideOverlay(): void
  setRunning(on: boolean): void
  setMode(mode: string): void
  setWeight(weight: number): void
  stepWeight(direction: 1 | -1): void
  /** Shows weights per cable (`cable`) or for both together (`total`), here and in the overlay. */
  setWeightView(view: string): void
  /**
   * Ends the set under way, keeping it in the history, and counts the next reps as a new set.
   * Sets also end whenever the resistance is released and begin when it goes on.
   */
  startSet(): void
  /**
   * A chime and the spoken count for each rep, played natively so they sound while another app is
   * in front, with other audio such as music lowered under them. Kept between app starts.
   */
  setRepSound(on: boolean): void
  /**
   * How loud the rep sound plays, as a share of the media volume: `quiet`, `normal` or `loud`.
   * Plays the chime at the new level, and is kept between app starts.
   */
  setRepSoundLevel(level: string): void
  /** Debug builds only: the next connection goes to a simulated trainer instead of Bluetooth. */
  setSimulated(on: boolean): void
}

/**
 * The trainer connection and floating controls. Both live in a native foreground service, so they
 * keep working while another app is in front and JS is paused.
 */
export const Trainer = requireNativeModule<TrainerNativeModule>('Trainer')
