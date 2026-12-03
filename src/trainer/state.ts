import { z } from 'zod'
import type {
  NativeHistory,
  NativeSaved,
  NativeTrainerState,
  NativeWorkout,
} from '../../modules/trainer'

export const modes = ['standard', 'eccentric', 'chain', 'speed'] as const

export type Mode = (typeof modes)[number]

export const repSoundLevels = ['quiet', 'normal', 'loud'] as const

/** How loud the rep sound plays, as a share of the phone's media volume. */
export type RepSoundLevel = (typeof repSoundLevels)[number]

export const weightViews = ['cable', 'total'] as const

/** Weights per cable, or for both cables together; the trainer always takes one cable's. */
export type WeightView = (typeof weightViews)[number]

const trainerStateSchema = z.object({
  connection: z.enum(['idle', 'searching', 'connecting', 'connected']),
  /** Why the last attempt ended; cleared when the next one starts. */
  problem: z.enum(['permission', 'bluetoothOff', 'notFound', 'lost', 'unsupported']).nullable(),
  deviceName: z.string().nullable(),
  /** The Bluetooth address of the trainer being connected to, or last connected. */
  address: z.string().nullable(),
  running: z.boolean(),
  mode: z.enum(modes),
  /** One cable's, in the trainer's unit, as are the limits. */
  weight: z.number(),
  minWeight: z.number(),
  maxWeight: z.number(),
  unit: z.enum(['kg', 'lb']),
  /** The trainer's error code, 0 when there is none. */
  fault: z.number().int(),
  overlay: z.boolean(),
  weightView: z.enum(weightViews),
  /** A chime for each rep, played natively. */
  repSound: z.boolean(),
  repSoundLevel: z.enum(repSoundLevels),
  /** Debug builds only: connections go to a simulated trainer. */
  simulated: z.boolean(),
})

export type TrainerState = z.infer<typeof trainerStateSchema>

/** Validates the state the native module sends; its enums arrive as plain strings. */
export function parseTrainerState(value: NativeTrainerState): TrainerState {
  return trainerStateSchema.parse(value)
}

const handleProgressSchema = z.object({
  /** This handle's reps in the set. */
  reps: z.number().int().nonnegative(),
  /** How far the cable is out: 0 at rest, 1 at the furthest pull seen since connecting. */
  position: z.number().min(0).max(1),
  /** How far the cable went in the handle's last rep, on the same scale; 0 before the first. */
  lastRep: z.number().min(0).max(1),
})

const workoutSchema = z.object({
  /** The set's reps, counted once when both handles finish one together. */
  reps: z.number().int().nonnegative(),
  left: handleProgressSchema,
  right: handleProgressSchema,
})

export type HandleProgress = z.infer<typeof handleProgressSchema>

export type Workout = z.infer<typeof workoutSchema>

/** Validates the set the native module sends with every live data reply. */
export function parseWorkout(value: NativeWorkout): Workout {
  return workoutSchema.parse(value)
}

const setRecordSchema = z.object({
  /** The set's reps, counted once when both handles finish one together. */
  reps: z.number().int().positive(),
  left: z.number().int().nonnegative(),
  right: z.number().int().nonnegative(),
  mode: z.enum(modes),
  /** One cable's, in the trainer's unit. */
  weight: z.number(),
  unit: z.enum(['kg', 'lb']),
  /** Epoch ms. */
  startedAt: z.number(),
  endedAt: z.number(),
})

const historySchema = z.object({ sets: z.array(setRecordSchema) })

export type SetRecord = z.infer<typeof setRecordSchema>

/** Validates the sets finished since connecting, oldest first. */
export function parseHistory(value: NativeHistory): SetRecord[] {
  return historySchema.parse(value).sets
}

export type Fault = 'overheating' | 'rope' | 'restart'

/** What the trainer's error code asks of the user, or null when there is no error. */
export function faultKind(fault: number): Fault | null {
  if (fault === 0) return null

  if (fault === 4) return 'overheating'

  if (fault === 5 || fault === 6) return 'rope'

  return 'restart'
}

export const openChoices = ['off', 'app', 'controls', 'minimised'] as const

/**
 * What opens as the app connects to the saved trainer by itself: nothing, the app, or the
 * floating controls as their panel or minimised to their bubble.
 */
export type OpenOnConnect = (typeof openChoices)[number]

const savedSchema = z.object({
  /** The phone can watch for a trainer for the app (Android 12 and later). */
  supported: z.boolean(),
  /** The one trainer kept, which the app connects to by itself as it turns on. */
  trainer: z.object({ address: z.string(), name: z.string() }).nullable(),
  open: z.enum(openChoices),
  /** The address of the trainer the user chose not to save, which is not offered again. */
  declined: z.string().nullable(),
})

export type Saved = z.infer<typeof savedSchema>

/** Validates the saved trainer as the native module sends it. */
export function parseSaved(value: NativeSaved): Saved {
  return savedSchema.parse(value)
}

const saveResults = ['saved', 'notSaved', 'busy', 'unavailable'] as const

export type SaveResult = (typeof saveResults)[number]

/** What became of saving a trainer; anything else counts as not saved. */
export function parseSaveResult(value: string): SaveResult {
  return z.enum(saveResults).catch('notSaved').parse(value)
}

/**
 * The connected trainer when it is one to offer saving: not the saved one, and not one the user
 * already chose not to save. Null otherwise, and on phones that cannot watch for a trainer.
 */
export function trainerToOffer(state: TrainerState, saved: Saved) {
  if (!saved.supported || state.connection !== 'connected' || state.address === null) return null

  if (state.address === saved.trainer?.address || state.address === saved.declined) return null

  return { address: state.address, name: state.deviceName ?? state.address }
}
