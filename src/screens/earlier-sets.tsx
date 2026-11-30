import { plural } from '@lingui/core/macro'
import { useLingui } from '@lingui/react/macro'
import { formatDuration } from '@/trainer/duration'
import { useTrainerLabels } from '@/trainer/labels'
import type { SetRecord } from '@/trainer/state'
import { useTrainerHistory, useTrainerState } from '@/trainer/use-trainer'
import { cablesIn, formatWeight } from '@/trainer/weight'
import { Empty } from '@/ui/primitives'
import { Sheet, SheetRows } from '@/ui/sheets'

/** The sets finished since connecting, newest first. Nothing is kept between connections. */
export function EarlierSetsSheet({ onDismiss }: { onDismiss: () => void }) {
  const { i18n, t } = useLingui()
  const sets = useTrainerHistory()
  const view = useTrainerState().weightView
  const labels = useTrainerLabels()

  const row = (set: SetRecord, number: number) => {
    const weight = formatWeight(set.weight * cablesIn(view), i18n.locale)
    const unit = labels.weightUnit(set.unit, view)
    const mode = labels.modes[set.mode]
    const { left, right } = set

    return {
      key: String(set.endedAt),
      headline: t({
        message: plural(set.reps, { one: `Set ${number}: # rep`, other: `Set ${number}: # reps` }),
        comment: 'A finished set in the list of earlier sets: its number and how many reps it had',
      }),
      supporting: t({
        message: `${mode}, ${weight} ${unit} · Left ${left}, right ${right}`,
        comment:
          'Under a finished set: its mode and weight, as in "Chain, 8 kg each", then each handle’s reps',
      }),
      trailing: formatDuration(set.endedAt - set.startedAt),
    }
  }

  return (
    <Sheet
      title={t({
        message: 'Earlier sets',
        comment: 'Title of the sheet listing the sets finished since connecting to the trainer',
      })}
      onDismiss={onDismiss}
    >
      {sets.length === 0 ? (
        <Empty
          glyph='history'
          title={t({ message: 'No sets yet', comment: 'Earlier sets sheet when nothing finished' })}
          message={t({
            message: 'A set ends when you stop the weight or start a new one.',
            comment: 'Earlier sets sheet when nothing finished: what makes a set appear here',
          })}
        />
      ) : (
        <SheetRows rows={sets.map((set, index) => row(set, index + 1)).reverse()} />
      )}
    </Sheet>
  )
}
