import { Column, ListItem, Row, Text, useMaterialColors } from '@expo/ui/jetpack-compose'
import { useLingui } from '@lingui/react/macro'
import { type ReactNode, useRef } from 'react'
import { clip, fillMaxWidth, padding, weight } from '@/lib/compose-modifiers'
import { ModalSheet, type ModalSheetRef, SheetCardList } from '../../modules/android-components'
import { cardCorners } from './primitives'
import { Action } from './screen'

export type SheetProps = {
  title: string
  onDismiss: () => void
  children: ReactNode
}

/**
 * The app's one bottom sheet: it opens at its content's height up to half the screen, grows to
 * full height as its content scrolls, and closes the same way from Back, the scrim or Close at the
 * end of its title row. Never use Expo UI's ModalBottomSheet.
 */
export function Sheet({ title, onDismiss, children }: SheetProps) {
  const { t } = useLingui()
  const sheet = useRef<ModalSheetRef>(null)

  return (
    <ModalSheet ref={sheet} onDismissRequest={onDismiss}>
      <Column modifiers={[fillMaxWidth()]}>
        <Row verticalAlignment='center' modifiers={[fillMaxWidth(), padding(24, 0, 12, 12)]}>
          <Text style={{ typography: 'titleLarge' }} modifiers={[weight(1)]}>
            {title}
          </Text>
          <Action
            glyph='close'
            label={t({ message: 'Close', comment: 'Closes a bottom sheet' })}
            // Animates the sheet away; `onDismiss` follows once it is hidden.
            onPress={() => void sheet.current?.hide()}
          />
        </Row>
        {children}
      </Column>
    </ModalSheet>
  )
}

export type SheetRow = {
  key: string
  headline: string
  supporting: string
  /** A short value at the end, such as a time. */
  trailing: string
}

/** A sheet's rows as connected cards, the run's outer corners round and its joins tight. */
export function SheetRows({ rows }: { rows: SheetRow[] }) {
  const colors = useMaterialColors()

  return (
    <SheetCardList>
      {rows.map((row, index) => (
        <ListItem
          key={row.key}
          colors={{ containerColor: colors.surfaceContainerHigh }}
          modifiers={[fillMaxWidth(), clip(cardCorners(index, rows.length))]}
        >
          <ListItem.HeadlineContent>
            <Text>{row.headline}</Text>
          </ListItem.HeadlineContent>
          <ListItem.SupportingContent>
            <Text color={colors.onSurfaceVariant}>{row.supporting}</Text>
          </ListItem.SupportingContent>
          <ListItem.TrailingContent>
            <Text color={colors.onSurfaceVariant} style={{ typography: 'labelLarge' }}>
              {row.trailing}
            </Text>
          </ListItem.TrailingContent>
        </ListItem>
      ))}
    </SheetCardList>
  )
}
