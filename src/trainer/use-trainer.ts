import { useCallback, useEffect, useState, useSyncExternalStore } from 'react'
import { AppState } from 'react-native'
import { Trainer } from '../../modules/trainer'
import {
  parseHistory,
  parseSaved,
  parseTrainerState,
  parseWorkout,
  type Saved,
  type SetRecord,
  type TrainerState,
  type Workout,
} from './state'

let snapshot: TrainerState | null = null

let workoutSnapshot: Workout | null = null

let historySnapshot: SetRecord[] | null = null

function readState() {
  snapshot ??= parseTrainerState(Trainer.getState())

  return snapshot
}

function subscribe(listener: () => void) {
  // The native side sends the current state as soon as someone listens, then every change.
  const subscription = Trainer.addListener('onStateChange', (state) => {
    snapshot = parseTrainerState(state)
    listener()
  })

  return () => subscription.remove()
}

/** The trainer's live state, the same one the floating controls show. */
export function useTrainerState() {
  return useSyncExternalStore(subscribe, readState, readState)
}

function readWorkout() {
  workoutSnapshot ??= parseWorkout(Trainer.getWorkout())

  return workoutSnapshot
}

function subscribeWorkout(listener: () => void) {
  const subscription = Trainer.addListener('onWorkoutChange', (workout) => {
    workoutSnapshot = parseWorkout(workout)
    listener()
  })

  return () => subscription.remove()
}

/** The set under way: reps and where each cable is, about three times a second while it moves. */
export function useTrainerWorkout() {
  return useSyncExternalStore(subscribeWorkout, readWorkout, readWorkout)
}

function readHistory() {
  historySnapshot ??= parseHistory(Trainer.getHistory())

  return historySnapshot
}

function subscribeHistory(listener: () => void) {
  const subscription = Trainer.addListener('onHistoryChange', (history) => {
    historySnapshot = parseHistory(history)
    listener()
  })

  return () => subscription.remove()
}

/** The sets finished since connecting, oldest first; nothing is kept between connections. */
export function useTrainerHistory() {
  return useSyncExternalStore(subscribeHistory, readHistory, readHistory)
}

let savedSnapshot: Saved | null = null

function readSaved() {
  savedSnapshot ??= parseSaved(Trainer.getSaved())

  return savedSnapshot
}

function subscribeSaved(listener: () => void) {
  const subscription = Trainer.addListener('onSavedChange', (saved) => {
    savedSnapshot = parseSaved(saved)
    listener()
  })

  return () => subscription.remove()
}

/** The one saved trainer, and what opens as the app connects to it by itself. */
export function useSavedTrainer() {
  return useSyncExternalStore(subscribeSaved, readSaved, readSaved)
}

export type TrainerAccess = {
  /** Nearby devices (Android 12+) or location (older): needed to find and connect. */
  bluetooth: boolean
  /** Display over other apps: needed for the floating controls. */
  overlay: boolean
  /** Notifications: the trainer's connection while the app is not in front. Optional. */
  notifications: boolean
}

function readAccess(): TrainerAccess {
  return {
    bluetooth: Trainer.hasPermissions(),
    overlay: Trainer.canDrawOverlays(),
    notifications: Trainer.hasNotifications(),
  }
}

/**
 * Permissions are granted in system settings and in Android's own dialogs, so they are read again
 * whenever the app returns to the front and whenever `watched` changes, such as the connection:
 * a trainer that connects has been allowed.
 */
export function useTrainerAccess(watched: string) {
  const [access, setAccess] = useState(readAccess)
  const refresh = useCallback(() => setAccess(readAccess()), [])

  useEffect(() => {
    refresh()
  }, [refresh, watched])

  useEffect(() => {
    const subscription = AppState.addEventListener('change', (next) => {
      if (next === 'active') refresh()
    })

    return () => subscription.remove()
  }, [refresh])

  return { access, refresh }
}
