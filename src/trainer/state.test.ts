import { describe, expect, it } from 'vitest'
import type { NativeHistory, NativeTrainerState, NativeWorkout } from '../../modules/trainer'
import {
  faultKind,
  parseHistory,
  parseSaveResult,
  parseTrainerState,
  parseWorkout,
  type Saved,
  trainerToOffer,
} from './state'

const connected: NativeTrainerState = {
  connection: 'connected',
  problem: null,
  deviceName: 'P1 Max',
  address: 'AA:BB:CC:DD:EE:FF',
  running: true,
  mode: 'chain',
  weight: 12.5,
  minWeight: 2,
  maxWeight: 75,
  unit: 'kg',
  fault: 0,
  overlay: false,
  weightView: 'cable',
  repSound: true,
  repSoundLevel: 'normal',
  simulated: false,
}

const workout: NativeWorkout = {
  reps: 7,
  left: { reps: 5, position: 0.42, lastRep: 0.97 },
  right: { reps: 4, position: 0, lastRep: 1 },
}

describe('trainer state', () => {
  it('accepts the state the native module sends', () => {
    expect(parseTrainerState(connected)).toEqual(connected)
  })

  it('rejects modes and connections it does not know', () => {
    expect(() => parseTrainerState({ ...connected, mode: 'turbo' })).toThrow()
    expect(() => parseTrainerState({ ...connected, connection: 'paired' })).toThrow()
    expect(() => parseTrainerState({ ...connected, weightView: 'both' })).toThrow()
    expect(parseTrainerState({ ...connected, problem: 'unsupported' }).problem).toBe('unsupported')
  })

  it('accepts the set the native module sends', () => {
    expect(parseWorkout(workout)).toEqual(workout)
  })

  it('rejects positions off the meter and broken counts', () => {
    expect(() => parseWorkout({ ...workout, left: { ...workout.left, position: 1.2 } })).toThrow()
    expect(() => parseWorkout({ ...workout, right: { ...workout.right, lastRep: -0.1 } })).toThrow()
    expect(() => parseWorkout({ ...workout, reps: 2.5 })).toThrow()
    expect(() => parseWorkout({ ...workout, reps: -1 })).toThrow()
  })

  it('accepts the sets the native module keeps', () => {
    const history: NativeHistory = {
      sets: [
        {
          reps: 8,
          left: 8,
          right: 7,
          mode: 'eccentric',
          weight: 10,
          unit: 'kg',
          startedAt: 1_760_000_000_000,
          endedAt: 1_760_000_045_000,
        },
      ],
    }

    expect(parseHistory(history)).toEqual(history.sets)
    expect(parseHistory({ sets: [] })).toEqual([])
  })

  it('rejects kept sets without reps or with an unknown mode', () => {
    const set = {
      reps: 1,
      left: 1,
      right: 0,
      mode: 'standard',
      weight: 6,
      unit: 'kg',
      startedAt: 0,
      endedAt: 1,
    }

    expect(() => parseHistory({ sets: [{ ...set, reps: 0 }] })).toThrow()
    expect(() => parseHistory({ sets: [{ ...set, mode: 'turbo' }] })).toThrow()
  })

  it('tells overheating and rope faults from those that need a restart', () => {
    expect(faultKind(0)).toBeNull()
    expect(faultKind(4)).toBe('overheating')
    expect(faultKind(5)).toBe('rope')
    expect(faultKind(6)).toBe('rope')
    expect(faultKind(1)).toBe('restart')
    expect(faultKind(9)).toBe('restart')
  })
})

describe('saving a trainer', () => {
  const nothingSaved: Saved = {
    supported: true,
    trainer: null,
    open: 'off',
    declined: null,
  }

  const state = parseTrainerState(connected)

  it('offers a connected trainer that is neither saved nor declined', () => {
    expect(trainerToOffer(state, nothingSaved)).toEqual({
      address: 'AA:BB:CC:DD:EE:FF',
      name: 'P1 Max',
    })

    expect(
      trainerToOffer(state, {
        ...nothingSaved,
        trainer: { address: '11:22:33:44:55:66', name: 'P1 Plus' },
      }),
    ).not.toBeNull()
  })

  it('offers nothing for the saved trainer, a declined one, or while not connected', () => {
    expect(
      trainerToOffer(state, {
        ...nothingSaved,
        trainer: { address: 'AA:BB:CC:DD:EE:FF', name: 'P1 Max' },
      }),
    ).toBeNull()
    expect(trainerToOffer(state, { ...nothingSaved, declined: 'AA:BB:CC:DD:EE:FF' })).toBeNull()
    expect(trainerToOffer({ ...state, connection: 'connecting' }, nothingSaved)).toBeNull()
    expect(trainerToOffer(state, { ...nothingSaved, supported: false })).toBeNull()
  })

  it('counts an answer it does not know as not saved', () => {
    expect(parseSaveResult('saved')).toBe('saved')
    expect(parseSaveResult('later')).toBe('notSaved')
  })
})
