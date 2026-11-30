import { useEffect, useRef, useState } from 'react'

/** Which of two stacked layers shows the items now, and what the other one held before. */
export type CrossfadeLayers<Item> = { front: 0 | 1; back: Item[] }

/**
 * Two layers in the same place for crossfading a list as items come and go, such as a list and its
 * empty state, so nothing around it shifts. The front layer shows the items as they are; when an
 * item is added or removed, the layers swap: the old front keeps the items as they were and fades
 * out while the new front fades in with the items as they are now. Changes to an item itself, such
 * as its text, show in place.
 *
 * Both layers stay mounted, so no native view is taken out from before another: that makes Compose
 * redraw the next one's list items without their slots for a frame.
 */
export function useCrossfade<Item extends { key: string }>(items: Item[]): CrossfadeLayers<Item> {
  const keys = items.map((item) => item.key).join('\n')

  const [layers, setLayers] = useState<{ keys: string } & CrossfadeLayers<Item>>({
    keys,
    front: 0,
    back: [],
  })

  // The items as last drawn, which the layer going to the back keeps while it fades out.
  const drawn = useRef(items)

  if (keys !== layers.keys) {
    setLayers({ keys, front: layers.front === 0 ? 1 : 0, back: drawn.current })
  }

  useEffect(() => {
    drawn.current = items
  })

  return { front: layers.front, back: layers.back }
}
