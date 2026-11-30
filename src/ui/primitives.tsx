import {
  AnimatedVisibility,
  Box,
  Column,
  EnterTransition,
  ExitTransition,
  Icon,
  IconButton,
  LazyColumn,
  ListItem,
  Switch,
  Text,
  TextButton,
  useMaterialColors,
} from '@expo/ui/jetpack-compose'
import type { ReactNode } from 'react'
import {
  animateContentSize,
  background,
  clickable,
  clip,
  composeGeometry,
  fillMaxSize,
  fillMaxWidth,
  padding,
  toggleable,
} from '@/lib/compose-modifiers'
import { Crossfade, FillColumn } from '../../modules/android-components'
import { useCrossfade } from './crossfade'
import { type Glyph, glyphs } from './glyphs'

export type ListProps = {
  children: ReactNode
  bottomPadding?: number
  /** Card groups inset from the screen edges, as in settings. */
  grouped?: boolean
}

/**
 * The space between a grouped list's cards, and above the first: a collapsed app bar sits right on
 * the list, so the first card keeps the same distance from it as from the next card.
 */
const groupedGap = 20

/** A vertically scrolling list owning the screen body; every child is one lazy item. */
export function List({ children, bottomPadding = 16, grouped = false }: ListProps) {
  return (
    <LazyColumn
      modifiers={[fillMaxSize()]}
      contentPadding={
        grouped
          ? { start: 16, end: 16, top: groupedGap, bottom: Math.max(bottomPadding, 32) }
          : { top: 4, bottom: bottomPadding }
      }
      verticalArrangement={grouped ? { spacedBy: groupedGap } : undefined}
    >
      {children}
    </LazyColumn>
  )
}

/**
 * A screen body of cards, inset and spaced like a grouped list, with `fill` taking all the height
 * left below them, such as the screen's main action. As a large app bar collapses, `fill` grows
 * into the room it leaves; once the cards leave too little, the body scrolls.
 */
export function FillList({ children, fill }: { children: ReactNode; fill?: ReactNode }) {
  return <FillColumn fill={fill ?? null}>{children}</FillColumn>
}

/** A run of cards spaced like a grouped list's, such as one page of a `Fade`. */
export function Cards({ children }: { children: ReactNode }) {
  return (
    <Column modifiers={[fillMaxWidth()]} verticalArrangement={{ spacedBy: groupedGap }}>
      {children}
    </Column>
  )
}

/**
 * Content shown one page at a time in the same place, such as a `FillList`'s cards: changing
 * `page` fades the old page out and the new one in, and what sits below follows the height. Give
 * each page one root, such as `Cards`.
 */
export function Fade<Page extends string>({
  page,
  pages,
}: {
  page: Page
  pages: Record<Page, ReactNode>
}) {
  return <Crossfade page={page} pages={pages} />
}

export type GroupRow = {
  key: string
  label: string
  /** One short line; rows without it stay single-line with the glyph centred. */
  value?: string
  glyph?: Glyph
  /** A trailing switch for a setting that is on or off; the whole row flips it. */
  checked?: boolean
  /** A trailing icon button for something done to the row itself, such as removing it. */
  action?: { glyph: Glyph; label: string; onPress: () => void }
  onPress?: () => void
  /**
   * Folded away in place while true, and unfolded while false: for a row that comes and goes,
   * such as a setting of something that may not be there. Rows that are always shown leave it out.
   */
  hidden?: boolean
  /**
   * What the row is about now, for a row that turns into another in the same place, such as an
   * empty state becoming the thing saved: when it changes, the card stays and its icon, text and
   * trailing control fade over.
   */
  contentKey?: string
}

/** Where a row sits in a run of card rows: the run's outer corners are round, its joins tight. */
export function cardCorners(index: number, count: number) {
  const top = index === 0 ? 20 : 4
  const bottom = index === count - 1 ? 20 : 4

  return composeGeometry.RoundedCorner({
    topStart: top,
    topEnd: top,
    bottomStart: bottom,
    bottomEnd: bottom,
  })
}

/** The title above a group, in the primary colour like Material settings headers. */
function GroupTitle({ title }: { title: string }) {
  const colors = useMaterialColors()

  return (
    <Text
      color={colors.primary}
      modifiers={[padding(4, 0, 4, 0)]}
      style={{ typography: 'titleSmall' }}
    >
      {title}
    </Text>
  )
}

/** A card for free-form content, matching the card groups around it. */
export function Section({ children }: { children: ReactNode }) {
  const colors = useMaterialColors()

  return (
    <Column
      modifiers={[
        fillMaxWidth(),
        clip(composeGeometry.RoundedCorner(20)),
        background(colors.surfaceContainerHigh),
        padding(16, 16, 16, 16),
        animateContentSize(),
      ]}
      verticalArrangement={{ spacedBy: 12 }}
    >
      {children}
    </Column>
  )
}

/**
 * What tapping a row does. A switch row is one toggle for TalkBack, announced with its state; its
 * switch takes no input of its own.
 */
function rowPress({ checked, onPress }: GroupRow) {
  if (!onPress) return []

  return checked === undefined
    ? [clickable(onPress)]
    : [toggleable(checked, onPress, { role: 'switch' })]
}

const contentEnter = EnterTransition.fadeIn()

const contentExit = ExitTransition.fadeOut()

/** How a hidden row unfolds and folds away. */
const rowEnter = EnterTransition.expandVertically().plus(EnterTransition.fadeIn())

const rowExit = ExitTransition.fadeOut().plus(ExitTransition.shrinkVertically())

/**
 * A titled group of connected card rows: the group's outer corners are round, the joins between
 * rows are tight, like Material settings lists. A row that is `hidden` folds away in place and
 * unfolds again, and a row with a `contentKey` keeps its card while what is on it fades over.
 */
export function Group({ title, rows }: { title?: string; rows: GroupRow[] }) {
  // A row folding animates its own height; the group's would trail it, opening a gap under it.
  const folds = rows.some((row) => row.hidden !== undefined)
  // Corners as if the hidden rows were not there; one folding keeps its own.
  const shown = rows.filter((row) => !row.hidden)

  return (
    <Column modifiers={[fillMaxWidth()]} verticalArrangement={{ spacedBy: 8 }}>
      {title ? <GroupTitle title={title} /> : null}
      <Column
        modifiers={folds ? [fillMaxWidth()] : [fillMaxWidth(), animateContentSize()]}
        verticalArrangement={{ spacedBy: 2 }}
      >
        {rows.map((row, index) => {
          const place = rows.slice(0, index).filter((other) => !other.hidden).length
          const corners = cardCorners(place, row.hidden ? shown.length + 1 : shown.length)

          const card =
            row.contentKey === undefined ? (
              <Card key={row.key} row={row} corners={corners} />
            ) : (
              <FadingCard key={row.key} row={row} contentKey={row.contentKey} corners={corners} />
            )

          return row.hidden === undefined ? (
            card
          ) : (
            <AnimatedVisibility
              key={row.key}
              visible={!row.hidden}
              enterTransition={rowEnter}
              exitTransition={rowExit}
            >
              {card}
            </AnimatedVisibility>
          )
        })}
      </Column>
    </Column>
  )
}

type Corners = ReturnType<typeof cardCorners>

/** One card row. Without `corners` it is only the row's content, for a card drawn around it. */
function Card({ row, corners }: { row: GroupRow; corners?: Corners }) {
  const colors = useMaterialColors()

  return (
    <ListItem
      // Compose reads a ListItem's slots once, so a row that gains a slot is drawn afresh.
      key={`${row.glyph ? 'g' : ''}${row.value ? 'v' : ''}${row.checked === undefined ? '' : 's'}${row.action ? 'a' : ''}`}
      colors={{ containerColor: corners ? colors.surfaceContainerHigh : 'transparent' }}
      modifiers={[fillMaxWidth(), ...(corners ? [clip(corners)] : []), ...rowPress(row)]}
    >
      {row.glyph ? (
        <ListItem.LeadingContent>
          <Icon source={glyphs[row.glyph]} size={24} tint={colors.onSurfaceVariant} />
        </ListItem.LeadingContent>
      ) : null}
      <ListItem.HeadlineContent>
        <Text>{row.label}</Text>
      </ListItem.HeadlineContent>
      {row.value ? (
        <ListItem.SupportingContent>
          <Text color={colors.onSurfaceVariant} maxLines={1} overflow='ellipsis'>
            {row.value}
          </Text>
        </ListItem.SupportingContent>
      ) : null}
      {row.action ? (
        <ListItem.TrailingContent>
          <IconButton onClick={row.action.onPress}>
            <Icon
              source={glyphs[row.action.glyph]}
              size={24}
              tint={colors.onSurfaceVariant}
              contentDescription={row.action.label}
            />
          </IconButton>
        </ListItem.TrailingContent>
      ) : row.checked === undefined ? null : (
        <ListItem.TrailingContent>
          <Switch value={row.checked} />
        </ListItem.TrailingContent>
      )}
    </ListItem>
  )
}

/**
 * A card row that stays where it is while what is on it changes: when `contentKey` changes, the
 * icon, text and trailing control it showed fade out and the new ones fade in, on the same card.
 * Both stay mounted in two layers, so no list item is drawn without its slots for a frame.
 */
function FadingCard({
  row,
  contentKey,
  corners,
}: {
  row: GroupRow
  contentKey: string
  corners: Corners
}) {
  const colors = useMaterialColors()
  const { front, back } = useCrossfade([{ key: contentKey, row }])

  return (
    <Box modifiers={[fillMaxWidth(), clip(corners), background(colors.surfaceContainerHigh)]}>
      {([0, 1] as const).map((layer) => {
        const content = layer === front ? row : back[0]?.row

        return (
          <AnimatedVisibility
            key={layer}
            visible={layer === front}
            enterTransition={contentEnter}
            exitTransition={contentExit}
          >
            {content ? <Card row={content} /> : null}
          </AnimatedVisibility>
        )
      })}
    </Box>
  )
}

/**
 * A paragraph of running text in a plain list, such as a licence, inset from the screen edges and
 * set apart from the next one.
 */
export function Paragraph({ children }: { children: string }) {
  const colors = useMaterialColors()

  return (
    <Text
      color={colors.onSurfaceVariant}
      style={{ typography: 'bodyMedium' }}
      modifiers={[fillMaxWidth(), padding(16, 0, 16, 12)]}
    >
      {children}
    </Text>
  )
}

export type EmptyProps = {
  glyph: Glyph
  title: string
  message: string
}

/** What a place holds nothing of yet, such as a sheet before its first row, and how that changes. */
export function Empty({ glyph, title, message }: EmptyProps) {
  const colors = useMaterialColors()

  return (
    <Column
      horizontalAlignment='center'
      verticalArrangement={{ spacedBy: 12 }}
      modifiers={[fillMaxWidth(), padding(32, 48, 32, 32)]}
    >
      <Icon source={glyphs[glyph]} size={48} tint={colors.onSurfaceVariant} />
      <Text style={{ typography: 'titleLarge', textAlign: 'center' }}>{title}</Text>
      <Text
        color={colors.onSurfaceVariant}
        style={{ typography: 'bodyMedium', textAlign: 'center' }}
      >
        {message}
      </Text>
    </Column>
  )
}

export type NoticeProps = {
  glyph: Glyph
  message: string
  actionLabel?: string
  onAction?: () => void
  tone?: 'neutral' | 'error'
}

/**
 * An inline message among a screen's cards, such as a missing permission with the action that
 * grants it.
 */
export function Notice({ glyph, message, actionLabel, onAction, tone = 'neutral' }: NoticeProps) {
  const colors = useMaterialColors()
  const container = tone === 'error' ? colors.errorContainer : colors.surfaceContainerHigh
  const content = tone === 'error' ? colors.onErrorContainer : colors.onSurfaceVariant

  const action = actionLabel && onAction ? { label: actionLabel, run: onAction } : null

  return (
    <ListItem
      // Compose reads a ListItem's slots once, so a notice that gains an action is drawn afresh.
      key={action ? 'action' : 'plain'}
      colors={{ containerColor: container, contentColor: content }}
      modifiers={[fillMaxWidth(), clip(composeGeometry.RoundedCorner(16))]}
    >
      <ListItem.LeadingContent>
        <Icon source={glyphs[glyph]} size={24} tint={content} />
      </ListItem.LeadingContent>
      <ListItem.HeadlineContent>
        <Text color={content} style={{ typography: 'bodyMedium' }}>
          {message}
        </Text>
      </ListItem.HeadlineContent>
      {action ? (
        <ListItem.TrailingContent>
          <TextButton onClick={action.run}>
            <Text>{action.label}</Text>
          </TextButton>
        </ListItem.TrailingContent>
      ) : null}
    </ListItem>
  )
}
