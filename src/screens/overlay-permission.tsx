import { useLingui } from '@lingui/react/macro'
import { StatusDialog } from '@/ui/dialogs'
import { Trainer } from '../../modules/trainer'

/**
 * Before opening Android's settings for Display over other apps, which the floating controls
 * need: what to do there, since the app cannot ask for it in a dialog of Android's own.
 */
export function OverlayPermissionDialog({
  onOpen,
  onDismiss,
}: {
  /** Android's settings are about to open. */
  onOpen?: () => void
  onDismiss: () => void
}) {
  const { t } = useLingui()

  const open = async () => {
    onDismiss()
    onOpen?.()
    // The controls run under a notification: asked for here, where they are set up, so that
    // connecting asks for Bluetooth alone.
    await Trainer.requestNotifications().catch(() => false)
    Trainer.openOverlaySettings()
  }

  return (
    <StatusDialog
      title={t({
        message: 'Allow the floating controls',
        comment: 'Dialog title before opening Android’s Display over other apps settings',
      })}
      message={t({
        message: 'On the next screen, tap Tension and turn on Allow display over other apps.',
        comment:
          'Dialog before opening Android’s list of apps allowed to display over other apps; the switch is named so there',
      })}
      confirmLabel={t({ message: 'Open settings', comment: 'Opens a system settings screen' })}
      dismissLabel={t({ message: 'Cancel', comment: 'Closes a dialog without changes' })}
      onConfirm={() => void open()}
      onDismiss={onDismiss}
    />
  )
}
