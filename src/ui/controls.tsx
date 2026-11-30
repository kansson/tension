import {
  Button,
  Column,
  FilledTonalButton,
  Icon,
  LinearProgressIndicator,
  Row,
  Text,
  useMaterialColors,
} from '@expo/ui/jetpack-compose'
import type { ReactNode } from 'react'
import {
  background,
  clickable,
  clip,
  composeGeometry,
  fillMaxWidth,
  padding,
  weight,
} from '@/lib/compose-modifiers'
import {
  ConnectedButtonGroup,
  DualValue,
  type DualValueReading,
  HandleMeters,
  type HandleMetersProps,
  MainAction as NativeMainAction,
  StepperActions,
} from '../../modules/android-components'
import { type Glyph, glyphs } from './glyphs'

export type StatusProps = {
  title: string
  /** A line under the title, such as what to do next. */
  message?: string
  /** Something is under way, such as a search: a moving bar below the text. */
  busy?: boolean
  actionLabel: string
  onAction: () => void
  /** The main thing to do on the screen fills; anything else is tonal. */
  emphasis?: 'filled' | 'tonal'
}

/** A card stating where something stands, with the one action that changes it. */
export function Status({
  title,
  message,
  busy = false,
  actionLabel,
  onAction,
  emphasis = 'filled',
}: StatusProps) {
  const colors = useMaterialColors()
  const ActionButton = emphasis === 'filled' ? Button : FilledTonalButton

  return (
    <Column modifiers={[fillMaxWidth()]} verticalArrangement={{ spacedBy: 12 }}>
      <Row verticalAlignment='center' horizontalArrangement={{ spacedBy: 12 }}>
        <Column modifiers={[weight(1)]} verticalArrangement={{ spacedBy: 2 }}>
          <Text style={{ typography: 'titleMedium' }}>{title}</Text>
          {message === undefined ? null : (
            <Text color={colors.onSurfaceVariant} style={{ typography: 'bodyMedium' }}>
              {message}
            </Text>
          )}
        </Column>
        <ActionButton onClick={onAction}>
          <Text>{actionLabel}</Text>
        </ActionButton>
      </Row>
      {busy ? <LinearProgressIndicator modifiers={[fillMaxWidth()]} /> : null}
    </Column>
  )
}

export type Choice<Key extends string> = {
  key: Key
  label: string
  glyph: Glyph
}

/** One choice among a few, as connected toggle buttons; the chosen one widens to show its label. */
export function Choices<Key extends string>({
  choices,
  selected,
  onSelect,
}: {
  choices: Choice<Key>[]
  selected: Key
  onSelect: (key: Key) => void
}) {
  return (
    <ConnectedButtonGroup
      items={choices.map((choice) => ({
        key: choice.key,
        label: choice.label,
        icon: <Icon source={glyphs[choice.glyph]} size={24} />,
        checked: choice.key === selected,
        onPress: () => onSelect(choice.key),
      }))}
    />
  )
}

/** The space between connected buttons, Material's `ButtonGroupDefaults.ConnectedSpaceBetween`. */
const connectedGap = 2

export type StepperProps = {
  /** The value read two ways, such as a weight for each cable and in total, top to bottom. */
  readings: [DualValueReading, DualValueReading]
  /** The reading shown large, which the buttons step and typing sets. */
  selected: 0 | 1
  canDecrease: boolean
  canIncrease: boolean
  decreaseLabel: string
  increaseLabel: string
  /** Says what switching does, such as showing the total. */
  switchLabel: string
  onStep: (direction: 1 | -1) => void
  onSwitch: () => void
  /** Tapping the value, to type an exact one. */
  onEdit: () => void
  /** Shown with the stepper, such as the dialog its value opens. */
  children?: ReactNode
}

/**
 * A value in a card, read two ways at once with the selected reading large, and buttons joined
 * below it: − and + step it, and the last button switches which reading is selected. Tapping the
 * value asks for an exact one. The card and the buttons sit as close as the buttons do, square
 * where they meet.
 */
export function Stepper({
  readings,
  selected,
  canDecrease,
  canIncrease,
  decreaseLabel,
  increaseLabel,
  switchLabel,
  onStep,
  onSwitch,
  onEdit,
  children,
}: StepperProps) {
  const colors = useMaterialColors()

  return (
    <Column modifiers={[fillMaxWidth()]} verticalArrangement={{ spacedBy: connectedGap }}>
      <Column
        modifiers={[
          fillMaxWidth(),
          clip(
            composeGeometry.RoundedCorner({
              topStart: 20,
              topEnd: 20,
              bottomStart: 0,
              bottomEnd: 0,
            }),
          ),
          background(colors.surfaceContainerHigh),
          clickable(onEdit),
          padding(16, 16, 16, 16),
        ]}
        horizontalAlignment='center'
      >
        <DualValue readings={readings} selected={selected} />
      </Column>
      <StepperActions
        decreaseLabel={decreaseLabel}
        increaseLabel={increaseLabel}
        switchLabel={switchLabel}
        decreaseIcon={<Icon source={glyphs.decrease} size={24} />}
        increaseIcon={<Icon source={glyphs.increase} size={24} />}
        switchIcon={<Icon source={glyphs.switchView} size={24} />}
        decreaseEnabled={canDecrease}
        increaseEnabled={canIncrease}
        onDecrease={() => onStep(-1)}
        onIncrease={() => onStep(1)}
        onSwitch={onSwitch}
      />
      {children}
    </Column>
  )
}

/**
 * The screen's main action as a large filled button, at least 64 dp tall and as tall as the room
 * it is given, such as the fill of a `FillList`. `stop` draws it as halting something; switching
 * between the two springs its colour across.
 */
export function MainAction({
  label,
  tone = 'go',
  onPress,
}: {
  label: string
  tone?: 'go' | 'stop'
  onPress: () => void
}) {
  return <NativeMainAction label={label} stop={tone === 'stop'} onPress={onPress} />
}

export type RepMetersProps = Omit<HandleMetersProps, 'action'> & {
  /** A button at the end of the total's card, such as starting a new set. */
  action?: { glyph: Glyph; label: string; onPress: () => void }
}

/**
 * A set as it happens: its rep count large on top, with an optional action beside it, and a meter
 * per handle that fills as the cable is pulled out, marks how far its last rep went and counts the
 * handle's reps, popping on each one.
 */
export function RepMeters({ action, ...meters }: RepMetersProps) {
  return (
    <HandleMeters
      {...meters}
      action={
        action
          ? {
              label: action.label,
              icon: <Icon source={glyphs[action.glyph]} size={24} />,
              onPress: action.onPress,
            }
          : undefined
      }
    />
  )
}
