import { describe, expect, it } from 'vitest'
import { formatDuration } from './duration'

describe('durations', () => {
  it('reads as minutes and seconds', () => {
    expect(formatDuration(45_000)).toBe('0:45')
    expect(formatDuration(723_400)).toBe('12:03')
    expect(formatDuration(0)).toBe('0:00')
  })

  it('never goes below zero', () => {
    expect(formatDuration(-2_000)).toBe('0:00')
  })
})
