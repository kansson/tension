import type { WeightView } from './state'

/** How many cables a shown weight covers: one, or both together. */
export function cablesIn(view: WeightView) {
  return view === 'total' ? 2 : 1
}

/**
 * The finest weight the app sets on a cable, as `Trainer.WEIGHT_RESOLUTION` natively: half a unit,
 * so a total moves in whole units.
 */
export const weightResolution = 0.5

/** The longest weight that can be typed, such as 150.5: enough for any total the trainer takes. */
export const typedWeightLength = 5

export type TypedWeight = {
  /** What was typed, as a number. */
  typed: number
  /** Each cable's weight to set, in half units, within the trainer's range. */
  weight: number
  /** Why the weight is not what was typed, or null when it is. */
  change: 'rounded' | 'lowered' | 'raised' | null
}

/**
 * Reads any number typed for `cables` cables as each cable's weight. Both cables pull the same in
 * half units, so a weight between those rounds down to the one below; a weight outside the
 * trainer's range comes to its nearest end. Null when nothing that reads as a number was typed.
 */
export function readTypedWeight(text: string, min: number, max: number, cables = 1) {
  const trimmed = text.trim().replace(',', '.')
  const typed = Number(trimmed)

  if (trimmed === '' || !Number.isFinite(typed)) return null

  // The small allowance keeps an exact split, such as 16.8 / 2, from rounding below itself.
  const each = Math.floor(typed / cables / weightResolution + 1e-9) * weightResolution

  if (each > max) return { typed, weight: max, change: 'lowered' } satisfies TypedWeight

  if (each < min) return { typed, weight: min, change: 'raised' } satisfies TypedWeight

  return {
    typed,
    weight: each,
    change: each * cables === typed ? null : 'rounded',
  } satisfies TypedWeight
}

/** A weight with at most one decimal in the given locale: 12, 12.5 or 12,5. */
export function formatWeight(value: number, locale: string) {
  return new Intl.NumberFormat(locale, { maximumFractionDigits: 1 }).format(value)
}
