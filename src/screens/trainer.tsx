import { plural } from '@lingui/core/macro'
import { useLingui } from '@lingui/react/macro'
import { useIsFocused, useRouter } from 'expo-router'
import { useEffect, useRef, useState } from 'react'
import { AppState } from 'react-native'
import { useTrainerLabels } from '@/trainer/labels'
import { faultKind, type Mode, modes, trainerToOffer, type WeightView } from '@/trainer/state'
import {
  useSavedTrainer,
  useTrainerAccess,
  useTrainerState,
  useTrainerWorkout,
} from '@/trainer/use-trainer'
import { cablesIn, formatWeight, readTypedWeight, typedWeightLength } from '@/trainer/weight'
import { type Choice, Choices, MainAction, RepMeters, Status, Stepper } from '@/ui/controls'
import { NumberDialog } from '@/ui/dialogs'
import type { Glyph } from '@/ui/glyphs'
import { Cards, Fade, FillList, Notice, type NoticeProps, Section } from '@/ui/primitives'
import { Action, Screen, ToggleAction } from '@/ui/screen'
import { Trainer } from '../../modules/trainer'
import { EarlierSetsSheet } from './earlier-sets'
import { OverlayPermissionDialog } from './overlay-permission'
import { SaveTrainerDialog } from './save-trainer'

/** A typed weight that had to change, to show as typed beside the weight it became. */
type Adjustment = {
  weight: number
  typed: number
  view: WeightView
}

export function TrainerScreen() {
  const { i18n, t } = useLingui()
  const router = useRouter()
  const labels = useTrainerLabels()
  const state = useTrainerState()
  const workout = useTrainerWorkout()
  const saved = useSavedTrainer()
  // A trainer connected for the first time, or another than the saved one, is offered once, and
  // only on this screen: a dialog is a window of its own and would show over the screens above.
  const focused = useIsFocused()
  const offer = focused ? trainerToOffer(state, saved) : null
  const { access, refresh } = useTrainerAccess(state.connection)
  // Android stops asking after a denial or two; from then on only system settings can grant it.
  const [askedBluetooth, setAskedBluetooth] = useState(false)
  // Set while the user is away granting the overlay permission, to show the controls on return.
  const overlayPending = useRef(false)
  const [editingWeight, setEditingWeight] = useState(false)
  const [adjustment, setAdjustment] = useState<Adjustment | null>(null)
  const [showingHistory, setShowingHistory] = useState(false)
  const [askingOverlay, setAskingOverlay] = useState(false)

  useEffect(() => {
    const subscription = AppState.addEventListener('change', (next) => {
      if (next !== 'active' || !overlayPending.current) return

      overlayPending.current = false

      if (Trainer.canDrawOverlays()) Trainer.showOverlay()
    })

    return () => subscription.remove()
  }, [])

  const allowBluetooth = async () => {
    if (askedBluetooth) {
      Trainer.openAppSettings()

      return false
    }

    setAskedBluetooth(true)
    const granted = await Trainer.requestPermissions()

    refresh()

    return granted
  }

  const connect = async () => {
    if (access.bluetooth || (await allowBluetooth())) Trainer.connect()
  }

  const showFloating = async (show: boolean) => {
    if (!show) {
      Trainer.hideOverlay()

      return
    }

    if (!access.bluetooth && !(await allowBluetooth())) return

    // Only Android's settings can allow drawing over other apps: say what to turn on there.
    if (!Trainer.canDrawOverlays()) {
      setAskingOverlay(true)

      return
    }

    Trainer.showOverlay()
  }

  const name =
    state.deviceName ?? t({ message: 'Trainer', comment: 'Name for a trainer that has none' })

  const notice: NoticeProps | null = !access.bluetooth
    ? {
        glyph: 'bluetooth',
        message: t({
          message: 'Allow Nearby devices to find and connect to your trainer.',
          comment:
            'Notice asking for the Bluetooth permission. Nearby devices is its name in Android',
        }),
        actionLabel: askedBluetooth
          ? t({ message: 'Open settings', comment: 'Opens the app’s system settings' })
          : t({ message: 'Allow', comment: 'Asks for the Bluetooth permission' }),
        onAction: () => void allowBluetooth(),
      }
    : state.problem === 'bluetoothOff'
      ? {
          glyph: 'bluetoothOff',
          message: t({ message: 'Bluetooth is off.', comment: 'Notice when Bluetooth is off' }),
          actionLabel: t({ message: 'Turn on', comment: 'Asks Android to turn Bluetooth on' }),
          onAction: () => Trainer.requestBluetooth(),
        }
      : state.problem === 'notFound'
        ? {
            glyph: 'warning',
            message: t({
              message: 'No trainer found. Check that it is switched on and close by.',
              comment: 'Notice after a search for the trainer found nothing',
            }),
            actionLabel: t({ message: 'Try again', comment: 'Searches for the trainer again' }),
            onAction: () => void connect(),
          }
        : state.problem === 'lost'
          ? {
              glyph: 'warning',
              message: t({
                message: 'Connection lost.',
                comment: 'Notice after the trainer disconnected unexpectedly',
              }),
              actionLabel: t({ message: 'Reconnect', comment: 'Connects to the trainer again' }),
              onAction: () => void connect(),
            }
          : state.problem === 'unsupported'
            ? {
                glyph: 'warning',
                message: t({
                  message: 'This trainer isn’t supported, so the app won’t control it.',
                  comment:
                    'Notice after connecting to a trainer model, or one reporting a weight range, the app cannot control',
                }),
              }
            : null

  const fault = faultKind(state.fault)
  const code = state.fault

  const faultMessage =
    fault === 'overheating'
      ? t({
          message: 'The trainer is overheating. Let it cool down.',
          comment: 'Trainer error: the motor is too hot',
        })
      : fault === 'rope'
        ? t({ message: 'Check the rope.', comment: 'Trainer error: a problem with the cable' })
        : t({
            message: `Trainer error ${code}. Restart the trainer.`,
            comment: 'Trainer error that a restart fixes; the number is the trainer’s error code',
          })

  // The trainer takes each cable's weight. Both readings show; the selected one is stepped and typed.
  const view = state.weightView
  const otherView: WeightView = view === 'total' ? 'cable' : 'total'
  const cables = cablesIn(view)
  const unit = state.unit

  const eachUnit = labels.weightUnit(unit, 'cable')
  const totalUnit = labels.weightUnit(unit, 'total')

  const viewUnit = view === 'total' ? totalUnit : eachUnit

  // A typed weight that had to change stays shown as typed, with the weight used beside it in
  // parentheses, until the weight changes again.
  const shownAdjustment =
    adjustment?.weight === state.weight && adjustment.view === view ? adjustment : null

  const reading = (readingView: WeightView, readingUnit: string) => {
    const used = formatWeight(state.weight * cablesIn(readingView), i18n.locale)

    return readingView === shownAdjustment?.view
      ? {
          amount: formatWeight(shownAdjustment.typed, i18n.locale),
          annotation: `(*${used})`,
          unit: readingUnit,
        }
      : { amount: used, unit: readingUnit }
  }

  const modeGlyphs: Record<Mode, Glyph> = {
    standard: 'modeStandard',
    eccentric: 'modeEccentric',
    chain: 'modeChain',
    speed: 'modeSpeed',
  }

  const modeChoices: Choice<Mode>[] = modes.map((key) => ({
    key,
    glyph: modeGlyphs[key],
    label: labels.modes[key],
  }))

  const running = state.connection === 'connected' && state.running

  const repsLabel = (count: number) =>
    t({
      message: plural(count, { one: 'rep', other: 'reps' }),
      comment: 'Under a large rep count, as in "12 / reps"; the count itself is shown above',
    })

  const faultNotice =
    state.connection === 'connected' && fault ? (
      <Notice glyph='warning' message={faultMessage} tone='error' />
    ) : null

  // Everything that sets the trainer up. It gives way to the set's reps while the resistance is on.
  const controls = (
    <Cards>
      {notice ? <Notice {...notice} /> : null}
      <Section>
        {state.connection === 'connected' ? (
          <Status
            title={name}
            message={t({ message: 'Connected', comment: 'The trainer is connected' })}
            actionLabel={t({ message: 'Disconnect', comment: 'Disconnects from the trainer' })}
            onAction={() => Trainer.disconnect()}
            emphasis='tonal'
          />
        ) : state.connection === 'idle' ? (
          <Status
            title={t({ message: 'Not connected', comment: 'No trainer is connected' })}
            actionLabel={t({
              message: 'Connect',
              comment: 'Searches for and connects to the trainer',
            })}
            onAction={() => void connect()}
          />
        ) : (
          <Status
            title={
              state.connection === 'searching'
                ? t({ message: 'Searching…', comment: 'Looking for a trainer over Bluetooth' })
                : t({
                    message: `Connecting to ${name}…`,
                    comment: 'Connecting to the named trainer',
                  })
            }
            busy
            actionLabel={t({ message: 'Cancel', comment: 'Stops searching for the trainer' })}
            onAction={() => Trainer.disconnect()}
            emphasis='tonal'
          />
        )}
      </Section>
      {state.connection === 'connected' ? (
        <Choices
          choices={modeChoices}
          selected={state.mode}
          onSelect={(mode) => Trainer.setMode(mode)}
        />
      ) : null}
      {state.connection === 'connected' ? (
        <Stepper
          readings={[reading('cable', eachUnit), reading('total', totalUnit)]}
          selected={view === 'total' ? 1 : 0}
          canDecrease={state.weight > state.minWeight}
          canIncrease={state.weight < state.maxWeight}
          decreaseLabel={t({
            message: 'Lower the weight',
            comment: 'Button lowering the weight',
          })}
          increaseLabel={t({
            message: 'Raise the weight',
            comment: 'Button raising the weight',
          })}
          switchLabel={
            view === 'total'
              ? t({
                  message: 'Set the weight of each cable',
                  comment:
                    'Button beside − and + making them, and typing, change the weight of each cable',
                })
              : t({
                  message: 'Set the total weight',
                  comment:
                    'Button beside − and + making them, and typing, change both cables’ weight together',
                })
          }
          onStep={(direction) => {
            setAdjustment(null)
            Trainer.stepWeight(direction)
          }}
          onSwitch={() => Trainer.setWeightView(otherView)}
          onEdit={() => setEditingWeight(true)}
        >
          {editingWeight ? (
            <NumberDialog
              placeholder={formatWeight(state.weight * cables, i18n.locale)}
              maxLength={typedWeightLength}
              unit={viewUnit}
              confirmLabel={t({
                message: 'Set',
                comment: 'Sets the typed weight on the trainer',
              })}
              dismissLabel={t({ message: 'Cancel', comment: 'Closes the weight dialog' })}
              parse={(text) => readTypedWeight(text, state.minWeight, state.maxWeight, cables)}
              onConfirm={(typed) => {
                setEditingWeight(false)
                // Only rounding is shown beside the weight; a weight outside the range simply
                // becomes the nearest end, which the large reading shows.
                setAdjustment(
                  typed.change === 'rounded'
                    ? { weight: typed.weight, typed: typed.typed, view }
                    : null,
                )
                Trainer.setWeight(typed.weight)
              }}
              onDismiss={() => setEditingWeight(false)}
            />
          ) : null}
        </Stepper>
      ) : null}
      {faultNotice}
    </Cards>
  )

  // The set under way: its reps, and each handle's as its cable moves.
  const reps = (
    <Cards>
      {faultNotice}
      <RepMeters
        total={workout.reps}
        totalLabel={repsLabel(workout.reps)}
        totalDescription={t({
          message: plural(workout.reps, { one: '# rep in this set', other: '# reps in this set' }),
          comment: 'Spoken for the large rep count of the set under way',
        })}
        action={{
          glyph: 'newSet',
          label: t({
            message: 'New set',
            comment:
              'Button beside the rep count ending the set under way and counting reps from zero',
          }),
          onPress: () => Trainer.startSet(),
        }}
        handles={[
          {
            label: t({ message: 'Left', comment: 'The trainer’s left handle and cable' }),
            reps: workout.left.reps,
            repsLabel: repsLabel(workout.left.reps),
            description: t({
              message: plural(workout.left.reps, {
                one: 'Left handle, # rep',
                other: 'Left handle, # reps',
              }),
              comment: 'Spoken for the left handle’s meter: its reps in the set',
            }),
            position: workout.left.position,
            lastRep: workout.left.lastRep,
          },
          {
            label: t({ message: 'Right', comment: 'The trainer’s right handle and cable' }),
            reps: workout.right.reps,
            repsLabel: repsLabel(workout.right.reps),
            description: t({
              message: plural(workout.right.reps, {
                one: 'Right handle, # rep',
                other: 'Right handle, # reps',
              }),
              comment: 'Spoken for the right handle’s meter: its reps in the set',
            }),
            position: workout.right.position,
            lastRep: workout.right.lastRep,
          },
        ]}
      />
    </Cards>
  )

  return (
    <Screen
      title={t({ message: 'Tension', comment: 'Title of the main screen: the app name' })}
      appBar='large'
      actions={
        <>
          <ToggleAction
            glyph='floatingControls'
            label={t({
              message: 'Floating controls',
              comment:
                'App bar toggle showing mode, weight and start in a small window over other apps',
            })}
            checked={state.overlay}
            onToggle={() => void showFloating(!Trainer.getState().overlay)}
          />
          <Action
            glyph='history'
            label={t({
              message: 'Earlier sets',
              comment: 'App bar button opening the sets finished since connecting to the trainer',
            })}
            onPress={() => setShowingHistory(true)}
          />
          <ToggleAction
            glyph='repSound'
            label={t({
              message: 'Sound for each rep',
              comment:
                'App bar toggle playing a short chime and saying the count every time a rep is counted',
            })}
            checked={state.repSound}
            onToggle={() => Trainer.setRepSound(!Trainer.getState().repSound)}
          />
          <Action
            glyph='settings'
            label={t({ message: 'Settings', comment: 'App bar button opening the settings' })}
            onPress={() => router.push('/settings')}
          />
        </>
      }
    >
      <FillList
        fill={
          state.connection === 'connected' ? (
            <MainAction
              label={
                state.running
                  ? t({ message: 'Stop', comment: 'Releases the trainer’s resistance' })
                  : t({ message: 'Start', comment: 'Engages the trainer’s resistance' })
              }
              tone={state.running ? 'stop' : 'go'}
              onPress={() => Trainer.setRunning(!state.running)}
            />
          ) : null
        }
      >
        <Fade page={running ? 'reps' : 'controls'} pages={{ controls, reps }} />
      </FillList>
      {showingHistory ? <EarlierSetsSheet onDismiss={() => setShowingHistory(false)} /> : null}
      {askingOverlay ? (
        <OverlayPermissionDialog
          // The controls show once the user is back with the permission given.
          onOpen={() => {
            overlayPending.current = true
          }}
          onDismiss={() => setAskingOverlay(false)}
        />
      ) : null}
      {offer ? (
        <SaveTrainerDialog
          name={offer.name}
          replacing={saved.trainer?.name ?? null}
          dismissLabel={t({
            message: 'Later',
            comment: 'Puts off the offer to save the connected trainer',
          })}
          // Answered either way, this trainer is not offered again by itself; Settings still can.
          onDismiss={() => Trainer.declineTrainer(offer.address)}
        />
      ) : null}
    </Screen>
  )
}
