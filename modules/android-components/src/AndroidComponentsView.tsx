import { requireNativeView } from 'expo'
import type * as React from 'react'
import type { ReactNode, Ref } from 'react'
import type { NativeSyntheticEvent } from 'react-native'
import type { AppBarProps, ScaffoldProps } from './AndroidComponents.types'

type SlotProps = {
  slotName: string
  children: ReactNode
}

const SlotNativeView: React.ComponentType<SlotProps> = requireNativeView('ExpoUI', 'SlotView')

function Slot(props: SlotProps) {
  return <SlotNativeView {...props} />
}

const NativeScaffoldView: React.ComponentType<
  Omit<ScaffoldProps, 'topBar' | 'onSnackbarDismiss'> & {
    onSnackbarDismiss?: (event: NativeSyntheticEvent<Record<string, never>>) => void
  }
> = requireNativeView('AndroidComponents', 'ScaffoldView')

export function Scaffold(props: ScaffoldProps) {
  const { topBar, children, onSnackbarDismiss, ...restProps } = props

  return (
    <NativeScaffoldView
      {...restProps}
      onSnackbarDismiss={onSnackbarDismiss ? () => onSnackbarDismiss() : undefined}
    >
      {/* The native Scaffold resolves slots once, so the slot stays mounted. */}
      <Slot slotName='topBar'>{topBar}</Slot>
      {children}
    </NativeScaffoldView>
  )
}

type NativeAppBarProps = Omit<AppBarProps, 'navigationIcon' | 'actions'> & {
  children?: ReactNode
}

const NativeTopAppBarView: React.ComponentType<NativeAppBarProps> = requireNativeView(
  'AndroidComponents',
  'TopAppBarView',
)

const NativeLargeTopAppBarView: React.ComponentType<NativeAppBarProps> = requireNativeView(
  'AndroidComponents',
  'LargeTopAppBarView',
)

function appBarSlots({ navigationIcon, actions }: Omit<AppBarProps, 'title'>) {
  return (
    <>
      {/* Native app bars resolve slots once, so both stay mounted, empty or not. */}
      <Slot slotName='navigationIcon'>{navigationIcon}</Slot>
      <Slot slotName='actions'>{actions}</Slot>
    </>
  )
}

export function TopAppBar({ title, ...slots }: AppBarProps) {
  return <NativeTopAppBarView title={title}>{appBarSlots(slots)}</NativeTopAppBarView>
}

export function LargeTopAppBar({ title, ...slots }: AppBarProps) {
  return <NativeLargeTopAppBarView title={title}>{appBarSlots(slots)}</NativeLargeTopAppBarView>
}

const NativeFillColumnView: React.ComponentType<{ children: ReactNode }> = requireNativeView(
  'AndroidComponents',
  'FillColumnView',
)

/**
 * A screen body of cards, inset like a grouped list, with `fill` taking all the height left below
 * them. It hands drags to the Scaffold first, so a large app bar collapses above it and `fill`
 * grows into the room it leaves.
 */
export function FillColumn({ children, fill }: { children: ReactNode; fill: ReactNode }) {
  return (
    <NativeFillColumnView>
      {children}
      {/* Always mounted, so the fill can come and go without the native view losing its slot. */}
      <Slot slotName='fill'>{fill}</Slot>
    </NativeFillColumnView>
  )
}

const NativeCrossfadeView: React.ComponentType<{ children: ReactNode; page: string }> =
  requireNativeView('AndroidComponents', 'CrossfadeView')

/**
 * One of several pages of content in the same place. Changing `page` fades the old page out and
 * the new one in, and the height eases between them. Every page stays mounted, so the one leaving
 * can still be drawn; give each a single root, such as a column.
 */
export function Crossfade<Page extends string>({
  page,
  pages,
}: {
  page: Page
  pages: Record<Page, ReactNode>
}) {
  return (
    <NativeCrossfadeView page={page}>
      {Object.entries<ReactNode>(pages).map(([name, content]) => (
        <Slot key={name} slotName={`page:${name}`}>
          {content}
        </Slot>
      ))}
    </NativeCrossfadeView>
  )
}

export type ConnectedButtonGroupItem = {
  key: string
  /** Shown on the checked button and spoken for every one. */
  label: string
  icon: ReactNode
  checked: boolean
  onPress: () => void
}

const NativeConnectedButtonGroupView: React.ComponentType<{
  children: ReactNode
  labels: string[]
  checked: boolean[]
  onItemPress: (event: NativeSyntheticEvent<{ index: number }>) => void
}> = requireNativeView('AndroidComponents', 'ConnectedButtonGroupView')

/** A Material 3 Expressive connected button group of icon toggle buttons; the checked one is named. */
export function ConnectedButtonGroup({ items }: { items: ConnectedButtonGroupItem[] }) {
  return (
    <NativeConnectedButtonGroupView
      labels={items.map((item) => item.label)}
      checked={items.map((item) => item.checked)}
      onItemPress={(event) => items[event.nativeEvent.index]?.onPress()}
    >
      {items.map((item, index) => (
        <Slot key={item.key} slotName={`icon${index}`}>
          {item.icon}
        </Slot>
      ))}
    </NativeConnectedButtonGroupView>
  )
}

export type DualValueReading = {
  amount: string
  unit: string
  /** After the amount in the unit's style, such as the weight actually used: "(*16)". */
  annotation?: string
}

const NativeDualValueView: React.ComponentType<{
  amounts: string[]
  units: string[]
  annotations: string[]
  selected: number
}> = requireNativeView('AndroidComponents', 'DualValueView')

/**
 * One value read two ways, such as a weight per cable and in total, stacked top to bottom; the
 * `selected` reading is large and the change springs across.
 */
export function DualValue({
  readings,
  selected,
}: {
  readings: DualValueReading[]
  selected: number
}) {
  return (
    <NativeDualValueView
      amounts={readings.map((reading) => reading.amount)}
      units={readings.map((reading) => reading.unit)}
      annotations={readings.map((reading) => reading.annotation ?? '')}
      selected={selected}
    />
  )
}

export type StepperActionsProps = {
  decreaseLabel: string
  increaseLabel: string
  /** Switches how the value is read, such as per cable or in total. */
  switchLabel: string
  decreaseIcon: ReactNode
  increaseIcon: ReactNode
  switchIcon: ReactNode
  decreaseEnabled?: boolean
  increaseEnabled?: boolean
  onDecrease: () => void
  onIncrease: () => void
  onSwitch: () => void
}

const NativeStepperActionsView: React.ComponentType<{
  children: ReactNode
  decreaseLabel: string
  increaseLabel: string
  switchLabel: string
  decreaseEnabled: boolean
  increaseEnabled: boolean
  onDecrease: () => void
  onIncrease: () => void
  onSwitch: () => void
}> = requireNativeView('AndroidComponents', 'StepperActionsView')

/**
 * A stepper's buttons, joined below the card showing its value: − and + share the width and a
 * narrower button at the end switches how the value is read.
 */
export function StepperActions({
  decreaseIcon,
  increaseIcon,
  switchIcon,
  decreaseEnabled = true,
  increaseEnabled = true,
  onDecrease,
  onIncrease,
  onSwitch,
  ...labels
}: StepperActionsProps) {
  return (
    <NativeStepperActionsView
      {...labels}
      decreaseEnabled={decreaseEnabled}
      increaseEnabled={increaseEnabled}
      onDecrease={() => onDecrease()}
      onIncrease={() => onIncrease()}
      onSwitch={() => onSwitch()}
    >
      <Slot slotName='decreaseIcon'>{decreaseIcon}</Slot>
      <Slot slotName='increaseIcon'>{increaseIcon}</Slot>
      <Slot slotName='switchIcon'>{switchIcon}</Slot>
    </NativeStepperActionsView>
  )
}

export type MainActionProps = {
  label: string
  /** Halting something, drawn in the error colour instead of primary. */
  stop?: boolean
  onPress: () => void
}

const NativeMainActionView: React.ComponentType<{
  label: string
  stop: boolean
  onPress: () => void
}> = requireNativeView('AndroidComponents', 'MainActionView')

/**
 * A screen's main action: one large filled button taking all the room it is given, at least
 * 64 dp tall, whose colour springs between start and stop.
 */
export function MainAction({ label, stop = false, onPress }: MainActionProps) {
  return <NativeMainActionView label={label} stop={stop} onPress={() => onPress()} />
}

export type HandleMeter = {
  label: string
  reps: number
  /** Below the count, such as "reps". */
  repsLabel: string
  /** Spoken for the whole meter, such as "Left handle, 6 reps". */
  description: string
  /** How far the cable is out now, 0 at rest and 1 at the furthest pull seen. */
  position: number
  /** How far the cable went in the handle's last rep, on the same scale; 0 before the first. */
  lastRep: number
}

export type HandleMetersProps = {
  /** The set's reps, counted once when both handles finish one together. */
  total: number
  /** Below the total, such as "reps". */
  totalLabel: string
  /** Spoken for the total, such as "12 reps in this set". */
  totalDescription: string
  /** Left, then right. */
  handles: [HandleMeter, HandleMeter]
  /** A button at the end of the total's card, such as starting a new set. */
  action?: { label: string; icon: ReactNode; onPress: () => void }
}

const NativeHandleMetersView: React.ComponentType<{
  children: ReactNode
  actionLabel: string
  onAction: () => void
  total: number
  totalLabel: string
  totalDescription: string
  labels: string[]
  reps: number[]
  repsLabels: string[]
  descriptions: string[]
  positions: number[]
  lastReps: number[]
}> = requireNativeView('AndroidComponents', 'HandleMetersView')

/**
 * A set's reps live: the count on top and a meter per handle that fills as its cable is pulled,
 * marks how far its last rep went and counts that handle's reps, popping on each new one.
 */
export function HandleMeters({
  total,
  totalLabel,
  totalDescription,
  handles,
  action,
}: HandleMetersProps) {
  return (
    <NativeHandleMetersView
      actionLabel={action?.label ?? ''}
      onAction={() => action?.onPress()}
      total={total}
      totalLabel={totalLabel}
      totalDescription={totalDescription}
      labels={handles.map((handle) => handle.label)}
      reps={handles.map((handle) => handle.reps)}
      repsLabels={handles.map((handle) => handle.repsLabel)}
      descriptions={handles.map((handle) => handle.description)}
      positions={handles.map((handle) => handle.position)}
      lastReps={handles.map((handle) => handle.lastRep)}
    >
      {/* Always mounted: the native view resolves its slot once. */}
      <Slot slotName='actionIcon'>{action?.icon ?? null}</Slot>
    </NativeHandleMetersView>
  )
}

export type ModalSheetRef = {
  /** Animates the sheet away; `onDismissRequest` follows once it is hidden. */
  hide: () => Promise<void>
}

export type ModalSheetProps = {
  children: ReactNode
  ref?: Ref<ModalSheetRef>
  onDismissRequest: () => void
}

const NativeModalSheetView: React.ComponentType<ModalSheetProps> = requireNativeView(
  'AndroidComponents',
  'ModalSheetView',
)

/**
 * The app's one bottom sheet: it opens at its content's height up to half the screen, grows to
 * full height as its content scrolls, and has one native dismissal path for Back, the scrim and
 * `hide`.
 */
export function ModalSheet({ onDismissRequest, ...props }: ModalSheetProps) {
  return <NativeModalSheetView {...props} onDismissRequest={() => onDismissRequest()} />
}

const NativeSheetListView: React.ComponentType<{ children: ReactNode }> = requireNativeView(
  'AndroidComponents',
  'SheetListView',
)

/** A sheet's lazy list of connected cards; every child is one card. */
export function SheetCardList({ children }: { children: ReactNode }) {
  return <NativeSheetListView>{children}</NativeSheetListView>
}
