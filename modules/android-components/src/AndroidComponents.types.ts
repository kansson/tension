import type * as React from 'react'

export type TopAppBarScrollBehavior = 'exitUntilCollapsed' | 'pinned'

export type ScaffoldProps = {
  topBar?: React.ReactNode
  children?: React.ReactNode
  /**
   * Material 3 top app bar scroll behavior. The Scaffold owns the behavior and shares it with
   * the app bar rendered in `topBar`: `exitUntilCollapsed` for a large app bar, `pinned` (the
   * default) for a small one.
   */
  scrollBehavior?: TopAppBarScrollBehavior
  snackbarId?: number
  snackbarMessage?: string
  onSnackbarDismiss?: () => void
}

export type AppBarProps = {
  title: string
  navigationIcon?: React.ReactNode
  actions?: React.ReactNode
}
