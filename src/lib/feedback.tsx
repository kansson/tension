import { useRoute } from 'expo-router'
import { createContext, type ReactNode, useCallback, useContext, useMemo, useState } from 'react'

type AppFeedback = {
  id: number
  message: string
  /** The screen that said it, by its route key: only that screen shows it. */
  screen: string
}

type FeedbackContextValue = {
  feedback: AppFeedback | null
  clearFeedback: (id: number) => void
  showFeedback: (message: string, screen: string) => void
  /** Drops what a screen said, such as when it is left. */
  clearScreen: (screen: string) => void
}

const FeedbackContext = createContext<FeedbackContextValue | null>(null)

/**
 * Short confirmations and failures, shown as a snackbar by the Scaffold of the screen that said
 * them. A message belongs to its screen: it is dropped when the screen is left, and never follows
 * to the next one.
 */
export function FeedbackProvider({ children }: { children: ReactNode }) {
  const [feedback, setFeedback] = useState<AppFeedback | null>(null)

  const showFeedback = useCallback((message: string, screen: string) => {
    setFeedback({ id: Date.now(), message, screen })
  }, [])

  const clearFeedback = useCallback((id: number) => {
    setFeedback((current) => (current?.id === id ? null : current))
  }, [])

  const clearScreen = useCallback((screen: string) => {
    setFeedback((current) => (current?.screen === screen ? null : current))
  }, [])

  const value = useMemo(
    () => ({ clearFeedback, clearScreen, feedback, showFeedback }),
    [clearFeedback, clearScreen, feedback, showFeedback],
  )

  return <FeedbackContext.Provider value={value}>{children}</FeedbackContext.Provider>
}

/** Feedback for the screen this is used on: what it shows now, and how it says something new. */
export function useFeedback() {
  const context = useContext(FeedbackContext)
  const screen = useRoute().key

  if (!context) {
    throw new Error('Feedback is not available')
  }

  const { clearFeedback, clearScreen, feedback, showFeedback } = context

  return {
    /** What this screen said and still shows, or null. */
    feedback: feedback?.screen === screen ? feedback : null,
    clearFeedback,
    /** Drops whatever this screen said. */
    clearOwn: useCallback(() => clearScreen(screen), [clearScreen, screen]),
    showFeedback: useCallback(
      (message: string) => showFeedback(message, screen),
      [showFeedback, screen],
    ),
  }
}
