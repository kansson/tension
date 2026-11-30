import { useLingui } from '@lingui/react/macro'
import { useFeedback } from '@/lib/feedback'
import { parseSaveResult } from '@/trainer/state'
import { StatusDialog } from '@/ui/dialogs'
import { Trainer } from '../../modules/trainer'

export type SaveTrainerDialogProps = {
  /** The connected trainer to save. */
  name: string
  /** The trainer saved now, which this one would replace. */
  replacing: string | null
  /** Says no: Later for an offer the app made, Cancel where the user asked. */
  dismissLabel: string
  onDismiss: () => void
}

/**
 * Asks whether to save the connected trainer, so that Tension connects to it by itself as it is
 * turned on. Android then links the trainer in a dialog of its own, for which the app lets go of
 * the trainer and connects again after.
 */
export function SaveTrainerDialog({
  name,
  replacing,
  dismissLabel,
  onDismiss,
}: SaveTrainerDialogProps) {
  const { t } = useLingui()
  const { showFeedback } = useFeedback()

  const save = async () => {
    onDismiss()

    // A trainer that connects by itself says so in a notification: asked for here, where that
    // is set up.
    await Trainer.requestNotifications().catch(() => false)

    const result = parseSaveResult(await Trainer.saveTrainer().catch(() => 'notSaved'))

    if (result === 'saved') {
      showFeedback(
        t({
          message: `${name} saved`,
          comment: 'Snackbar once a trainer is saved; the placeholder is the trainer’s name',
        }),
      )
    } else if (result === 'notSaved') {
      showFeedback(
        t({
          message: 'The trainer wasn’t saved. Keep it switched on and close by, and try again.',
          comment:
            'Snackbar when Android did not find the trainer, or its dialog was declined, while saving it',
        }),
      )
    } else if (result === 'unavailable') {
      showFeedback(
        t({
          message: 'This phone can’t connect to a trainer automatically',
          comment: 'Snackbar when the phone cannot watch for the trainer',
        }),
      )
    }
  }

  return (
    <StatusDialog
      title={t({
        message: 'Connect automatically',
        comment: 'Title of the dialog offering to save the connected trainer',
      })}
      message={
        replacing === null
          ? t({
              message: `Save ${name} and connect to it automatically when it’s turned on. Choose Allow in the next dialog.`,
              comment:
                'Dialog offering to save the connected trainer; the placeholder is its name. Allow is the button in Android’s own dialog, which follows',
            })
          : t({
              message: `Save ${name} instead of ${replacing} and connect to it automatically when it’s turned on. Choose Allow in the next dialog.`,
              comment:
                'Dialog offering to save the connected trainer in place of the saved one; the placeholders are the connected trainer’s name, then the saved one’s. Allow is the button in Android’s own dialog, which follows',
            })
      }
      confirmLabel={
        replacing === null
          ? t({ message: 'Save', comment: 'Saves the connected trainer' })
          : t({
              message: 'Replace',
              comment: 'Saves the connected trainer in place of the saved one',
            })
      }
      dismissLabel={dismissLabel}
      onConfirm={() => void save()}
      onDismiss={onDismiss}
    />
  )
}
