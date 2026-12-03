import { useLingui } from '@lingui/react/macro'
import * as Application from 'expo-application'
import { useRouter } from 'expo-router'
import { useState } from 'react'
import { useFeedback } from '@/lib/feedback'
import { type Preferences, setPreference, type Theme, usePreferences } from '@/settings/preferences'
import { changeTheme } from '@/settings/theme'
import {
  openChoices,
  type OpenOnConnect,
  type RepSoundLevel,
  repSoundLevels,
} from '@/trainer/state'
import { useSavedTrainer, useTrainerAccess, useTrainerState } from '@/trainer/use-trainer'
import { ChoiceDialog, StatusDialog } from '@/ui/dialogs'
import { Group, type GroupRow, List } from '@/ui/primitives'
import { Screen } from '@/ui/screen'
import {
  checkForUpdates,
  showUpdate,
  updatesSupported,
  useUpdateState,
} from '@/updates/app-updates'
import { Trainer } from '../../modules/trainer'
import { OverlayPermissionDialog } from './overlay-permission'
import { SaveTrainerDialog } from './save-trainer'

type UpdateChannel = Preferences['updateChannel']

type Dialog =
  | 'theme'
  | 'updateChannel'
  | 'saveTrainer'
  | 'forgetTrainer'
  | 'open'
  | 'overlay'
  | 'repSoundLevel'
  | null

export function SettingsScreen() {
  const { i18n, t } = useLingui()
  const router = useRouter()
  const preferences = usePreferences()
  const state = useTrainerState()
  const saved = useSavedTrainer()
  const update = useUpdateState()
  const { access, refresh } = useTrainerAccess(state.connection)
  const { showFeedback } = useFeedback()
  const [dialog, setDialog] = useState<Dialog>(null)
  // Which permissions Android's own dialog has been shown for on this visit.
  const [asked, setAsked] = useState({ bluetooth: false, notifications: false })

  const themes: Record<Theme, string> = {
    system: t({ message: 'System default', comment: 'Theme option following the phone' }),
    light: t({ message: 'Light', comment: 'Theme option' }),
    dark: t({ message: 'Dark', comment: 'Theme option' }),
  }

  const channels: Record<UpdateChannel, string> = {
    stable: t({ message: 'Stable', comment: 'Update channel: tested releases only' }),
    nightly: t({
      message: 'Nightly',
      comment: 'Update channel: a build of the newest changes each day',
    }),
  }

  // The connected trainer, when it is not the saved one: it can be saved from here at any time.
  const connected =
    state.connection === 'connected' && state.address !== saved.trainer?.address
      ? (state.deviceName ?? state.address)
      : null

  // Rows fade and fold away after the trainer they were about is gone, so they keep the names they
  // last showed until then.
  const [names, setNames] = useState({
    saved: saved.trainer?.name ?? '',
    connected: connected ?? '',
  })

  const savedName = saved.trainer?.name ?? names.saved
  const connectedName = connected ?? names.connected

  if (savedName !== names.saved || connectedName !== names.connected) {
    setNames({ saved: savedName, connected: connectedName })
  }

  const opens: Record<OpenOnConnect, string> = {
    off: t({
      message: 'Nothing',
      comment: 'Choice of what opens when the saved trainer connects: only the connection is made',
    }),
    app: t({ message: 'Tension', comment: 'Choice of what opens: the app itself; its name' }),
    controls: t({
      message: 'Floating controls',
      comment: 'Choice of what opens: the small window of controls over other apps',
    }),
    minimised: t({
      message: 'Floating controls, minimised',
      comment: 'Choice of what opens: the floating controls as their small bubble',
    }),
  }

  const soundLevels: Record<RepSoundLevel, string> = {
    quiet: t({
      message: 'Quiet',
      comment: 'Rep sound level: softer than the phone’s media volume',
    }),
    normal: t({ message: 'Normal', comment: 'Rep sound level: the default' }),
    loud: t({
      message: 'Loud',
      comment: 'Rep sound level: louder than the phone’s media volume allows',
    }),
  }

  const chooseOpen = (open: OpenOnConnect) => {
    Trainer.setOpenOnConnect(open)

    // The floating controls need Android's permission to draw over other apps.
    if ((open === 'controls' || open === 'minimised') && !Trainer.canDrawOverlays()) {
      setDialog('overlay')
    }
  }

  const allowed = t({ message: 'Allowed', comment: 'Under a permission: Android allows it' })

  const notAllowed = t({
    message: 'Not allowed',
    comment: 'Under a permission: Android does not allow it yet',
  })

  // Android's own dialog first; after a refusal, or once Android stops showing it, the next tap
  // opens its settings instead.
  const allowBluetooth = async () => {
    if (asked.bluetooth) {
      Trainer.openAppSettings()

      return
    }

    setAsked((current) => ({ ...current, bluetooth: true }))
    await Trainer.requestPermissions().catch(() => false)
    refresh()
  }

  const allowNotifications = async () => {
    if (asked.notifications) {
      Trainer.openNotificationSettings()

      return
    }

    setAsked((current) => ({ ...current, notifications: true }))
    await Trainer.requestNotifications().catch(() => false)
    refresh()
  }

  // What Tension asks of Android, each where it is first needed; here they can be seen and changed.
  const permissionRows: GroupRow[] = [
    {
      key: 'bluetooth',
      glyph: 'bluetooth',
      label: t({
        message: 'Nearby devices',
        comment: 'Settings row: the Android permission for Bluetooth; its name there',
      }),
      value: access.bluetooth ? allowed : notAllowed,
      onPress: () => (access.bluetooth ? Trainer.openAppSettings() : void allowBluetooth()),
    },
    {
      key: 'notifications',
      glyph: 'notifications',
      label: t({
        message: 'Notifications',
        comment: 'Settings row: the Android permission to show notifications; its name there',
      }),
      value: access.notifications ? allowed : notAllowed,
      onPress: () =>
        access.notifications ? Trainer.openNotificationSettings() : void allowNotifications(),
    },
    {
      key: 'overlay',
      glyph: 'floatingControls',
      label: t({
        message: 'Display over other apps',
        comment: 'Settings row: the Android permission the floating controls need; its name there',
      }),
      value: access.overlay ? allowed : notAllowed,
      onPress: () => (access.overlay ? Trainer.openOverlaySettings() : setDialog('overlay')),
    },
  ]

  const savedTrainer = saved.trainer !== null

  // One card that turns from the empty state, to a trainer to save, to the saved trainer: it
  // stays where it is and only what is on it fades over.
  const trainerRow: GroupRow = savedTrainer
    ? {
        key: 'trainer',
        contentKey: 'saved',
        glyph: 'trainer',
        label: savedName,
        value: t({
          message: 'Connects automatically',
          comment: 'Under the saved trainer’s name: the app connects to it as it is turned on',
        }),
        action: {
          glyph: 'forget',
          label: t({
            message: 'Forget this trainer',
            comment: 'Button removing the saved trainer',
          }),
          onPress: () => setDialog('forgetTrainer'),
        },
      }
    : connected
      ? {
          key: 'trainer',
          contentKey: 'save',
          glyph: 'saveTrainer',
          label: t({
            message: 'Save this trainer',
            comment: 'Settings row saving the connected trainer; its name is shown below',
          }),
          value: connectedName,
          onPress: () => setDialog('saveTrainer'),
        }
      : {
          key: 'trainer',
          contentKey: 'none',
          glyph: 'trainer',
          label: t({ message: 'No trainer saved', comment: 'Settings row before saving one' }),
          value: t({
            message: 'Connect to a trainer to save it',
            comment: 'Under No trainer saved: how to save one',
          }),
        }

  const trainerRows: GroupRow[] = [
    trainerRow,
    // Only a saved trainer has it: it unfolds under the trainer as one is saved.
    {
      key: 'open',
      glyph: 'openOnConnect',
      label: t({
        message: 'Open on connect',
        comment:
          'Settings row choosing what opens when the app connects to the saved trainer by itself',
      }),
      value: opens[saved.open],
      hidden: !savedTrainer,
      onPress: () => setDialog('open'),
    },
    // Connected to another trainer than the saved one: it can take its place.
    {
      key: 'replace',
      glyph: 'saveTrainer',
      label: t({
        message: 'Save this trainer instead',
        comment:
          'Settings row saving the connected trainer in place of the saved one; its name is shown below',
      }),
      value: connectedName,
      hidden: !(savedTrainer && connected),
      onPress: () => setDialog('saveTrainer'),
    },
  ]

  const soundLevelRow: GroupRow = {
    key: 'repSoundLevel',
    glyph: 'repSound',
    label: t({
      message: 'Sound level',
      comment: 'Settings row choosing how loud the chime and spoken count for each rep play',
    }),
    value: soundLevels[state.repSoundLevel],
    onPress: () => setDialog('repSoundLevel'),
  }

  const appearanceRows: GroupRow[] = [
    {
      key: 'theme',
      glyph: 'theme',
      label: t({ message: 'Theme', comment: 'Settings row: light, dark or system' }),
      value: themes[preferences.theme],
      onPress: () => setDialog('theme'),
    },
    ...(Trainer.canChooseLanguage()
      ? [
          {
            key: 'language',
            glyph: 'language' as const,
            label: t({ message: 'Language', comment: 'Settings row opening the app’s language' }),
            value: i18n.locale === 'sv' ? 'Svenska' : 'English',
            onPress: () => Trainer.openLanguageSettings(),
          },
        ]
      : []),
  ]

  const updateValue =
    update.phase === 'checking'
      ? t({ message: 'Checking…', comment: 'Settings row while looking for updates' })
      : update.phase === 'current'
        ? t({ message: 'Up to date', comment: 'Settings row when no update is available' })
        : update.phase === 'available' ||
            update.phase === 'downloading' ||
            update.phase === 'installing' ||
            (update.phase === 'failed' && update.update !== null)
          ? t({ message: 'Update available', comment: 'Settings row when an update is available' })
          : update.phase === 'failed'
            ? t({
                message: 'Couldn’t check for updates',
                comment: 'Settings row when the releases could not be read',
              })
            : t({ message: 'Check now', comment: 'Settings row checking for updates' })

  const version = `${Application.nativeApplicationVersion ?? ''} (${Application.nativeBuildVersion ?? ''})`

  return (
    <Screen
      title={t({ message: 'Settings', comment: 'Title of the settings screen' })}
      appBar='large'
      navigation='back'
    >
      <List grouped>
        <Group
          title={t({
            message: 'Trainer',
            context: 'settings section',
            comment: 'Settings section about the saved trainer and the rep sound',
          })}
          rows={[...(saved.supported ? trainerRows : []), soundLevelRow]}
        />
        <Group
          title={t({
            message: 'Permissions',
            comment: 'Settings section showing what Android allows the app',
          })}
          rows={permissionRows}
        />
        <Group
          title={t({ message: 'Appearance', comment: 'Settings section' })}
          rows={appearanceRows}
        />
        {updatesSupported ? (
          <Group
            title={t({ message: 'Updates', comment: 'Settings section' })}
            rows={[
              {
                key: 'updateChannel',
                glyph: 'updateChannel',
                label: t({
                  message: 'Update channel',
                  comment: 'Settings row choosing which releases the app updates to',
                }),
                value: channels[preferences.updateChannel],
                onPress: () => setDialog('updateChannel'),
              },
              {
                key: 'checkUpdates',
                glyph: 'update',
                label: t({
                  message: 'Check for updates',
                  comment: 'Settings row looking for a newer version',
                }),
                value: updateValue,
                onPress: () =>
                  update.phase === 'idle' ||
                  update.phase === 'current' ||
                  (update.phase === 'failed' && update.update === null)
                    ? void checkForUpdates({ asked: true })
                    : showUpdate(),
              },
            ]}
          />
        ) : null}
        <Group
          title={t({ message: 'About', comment: 'Settings section about the app' })}
          rows={[
            {
              key: 'version',
              glyph: 'info',
              label: t({ message: 'Version', comment: 'Settings row showing the app version' }),
              value: version,
            },
            {
              key: 'licenses',
              glyph: 'licenses',
              label: t({
                message: 'Licenses',
                comment:
                  'Settings row opening the licenses of the open-source software the app uses',
              }),
              onPress: () => router.push('/licenses'),
            },
          ]}
        />
        {__DEV__ ? (
          <Group
            title={t({ message: 'Developer', comment: 'Settings section only in debug builds' })}
            rows={[
              {
                key: 'simulated',
                glyph: 'simulated',
                label: t({
                  message: 'Simulated trainer',
                  comment:
                    'Debug setting: Connect reaches a pretend trainer that lifts by itself instead of a real one',
                }),
                value: t({
                  message: 'From the next connection',
                  comment: 'Under Simulated trainer: when switching it takes effect',
                }),
                checked: state.simulated,
                onPress: () => Trainer.setSimulated(!Trainer.getState().simulated),
              },
            ]}
          />
        ) : null}
      </List>
      {dialog === 'theme' ? (
        <ChoiceDialog
          title={t({ message: 'Theme', comment: 'Dialog title' })}
          options={(['system', 'light', 'dark'] as const).map((value) => ({
            value,
            label: themes[value],
          }))}
          selected={preferences.theme}
          onSelect={(theme) => {
            setPreference('theme', theme)
            changeTheme(theme)
          }}
          onDismiss={() => setDialog(null)}
        />
      ) : dialog === 'saveTrainer' && connected ? (
        <SaveTrainerDialog
          name={connected}
          replacing={saved.trainer?.name ?? null}
          dismissLabel={t({ message: 'Cancel', comment: 'Closes a dialog without changes' })}
          onDismiss={() => setDialog(null)}
        />
      ) : dialog === 'forgetTrainer' ? (
        <StatusDialog
          title={t({
            message: 'Forget this trainer?',
            comment: 'Title of the dialog confirming that the saved trainer is removed',
          })}
          message={t({
            message: `Tension will no longer connect to ${savedName} automatically.`,
            comment:
              'Dialog confirming that the saved trainer is removed; the placeholder is its name',
          })}
          confirmLabel={t({ message: 'Forget', comment: 'Removes the saved trainer' })}
          dismissLabel={t({ message: 'Cancel', comment: 'Closes a dialog without changes' })}
          onConfirm={() => {
            setDialog(null)
            Trainer.forgetTrainer()
            showFeedback(
              t({
                message: 'Trainer forgotten',
                comment: 'Snackbar after removing the saved trainer',
              }),
            )
          }}
          onDismiss={() => setDialog(null)}
        />
      ) : dialog === 'overlay' ? (
        <OverlayPermissionDialog onDismiss={() => setDialog(null)} />
      ) : dialog === 'open' ? (
        <ChoiceDialog
          title={t({
            message: 'Open on connect',
            comment: 'Title of the dialog choosing what opens when the saved trainer connects',
          })}
          options={openChoices.map((value) => ({ value, label: opens[value] }))}
          selected={saved.open}
          onSelect={chooseOpen}
          // Choosing closes this dialog, but a choice may have opened the next one: the floating
          // controls' permission. Only this dialog is closed.
          onDismiss={() => setDialog((current) => (current === 'open' ? null : current))}
        />
      ) : dialog === 'repSoundLevel' ? (
        <ChoiceDialog
          title={t({
            message: 'Sound level',
            comment:
              'Title of the dialog choosing how loud the chime and spoken count for each rep play',
          })}
          options={repSoundLevels.map((value) => ({ value, label: soundLevels[value] }))}
          selected={state.repSoundLevel}
          onSelect={(level) => Trainer.setRepSoundLevel(level)}
          onDismiss={() => setDialog(null)}
        />
      ) : dialog === 'updateChannel' ? (
        <ChoiceDialog
          title={t({ message: 'Update channel', comment: 'Dialog title' })}
          options={(['stable', 'nightly'] as const).map((value) => ({
            value,
            label: channels[value],
          }))}
          selected={preferences.updateChannel}
          onSelect={(channel) => {
            setPreference('updateChannel', channel)
            void checkForUpdates({ asked: false })
          }}
          onDismiss={() => setDialog(null)}
        />
      ) : null}
    </Screen>
  )
}
