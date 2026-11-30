import { useLingui } from '@lingui/react/macro'
import type { Mode, WeightView } from './state'

/** The words for modes and weight units that every screen shows the same way. */
export function useTrainerLabels() {
  const { t } = useLingui()

  const modes: Record<Mode, string> = {
    standard: t({ message: 'Standard', comment: 'Resistance mode: the same load out and back' }),
    eccentric: t({
      message: 'Eccentric',
      comment: 'Resistance mode: heavier while lowering than while lifting',
    }),
    chain: t({
      message: 'Chain',
      comment: 'Resistance mode: the load rises the further the cable is pulled, like chains',
    }),
    speed: t({
      message: 'Speed',
      comment: 'Resistance mode: the load rises with how fast the cable moves',
    }),
  }

  /** After a weight, such as "kg each" or "kg total". */
  const weightUnit = (unit: string, view: WeightView) =>
    view === 'total'
      ? t({
          message: `${unit} total`,
          comment:
            'After the weight of both cables together; the unit is kg or lb, as in "16 kg total"',
        })
      : t({
          message: `${unit} each`,
          comment:
            'After the weight of each of the two cables; the unit is kg or lb, as in "8 kg each"',
        })

  return { modes, weightUnit }
}
