import { describe, expect, it } from 'vitest'
import { cablesIn, formatWeight, readTypedWeight } from './weight'

describe('weights', () => {
  it('reads a typed weight for each cable as it is, in half units', () => {
    expect(readTypedWeight(' 40 ', 2, 75)).toEqual({ typed: 40, weight: 40, change: null })
    expect(readTypedWeight('12,5', 2, 75)).toEqual({ typed: 12.5, weight: 12.5, change: null })
    expect(readTypedWeight('75', 2, 75)?.change).toBeNull()
  })

  it('splits any whole total evenly, with half units on each cable', () => {
    expect(cablesIn('total')).toBe(2)
    expect(readTypedWeight('16', 2, 75, 2)).toEqual({ typed: 16, weight: 8, change: null })
    expect(readTypedWeight('17', 2, 75, 2)).toEqual({ typed: 17, weight: 8.5, change: null })
    expect(readTypedWeight('150', 2, 75, 2)?.change).toBeNull()
  })

  it('rounds down to the half unit below', () => {
    expect(readTypedWeight('12.3', 2, 75)).toEqual({ typed: 12.3, weight: 12, change: 'rounded' })
    expect(readTypedWeight('16.6', 2, 75, 2)).toEqual({ typed: 16.6, weight: 8, change: 'rounded' })
  })

  it('brings weights outside the range to its ends', () => {
    expect(readTypedWeight('80', 2, 75)).toEqual({ typed: 80, weight: 75, change: 'lowered' })
    expect(readTypedWeight('99999', 2, 75, 2)).toEqual({
      typed: 99999,
      weight: 75,
      change: 'lowered',
    })
    expect(readTypedWeight('1', 2, 75)).toEqual({ typed: 1, weight: 2, change: 'raised' })
    expect(readTypedWeight('3', 2, 75, 2)?.change).toBe('raised')
  })

  it('reads nothing from text that is not a number', () => {
    expect(readTypedWeight('', 2, 75)).toBeNull()
    expect(readTypedWeight('kg', 2, 75)).toBeNull()
  })

  it('shows at most one decimal in the reader’s locale', () => {
    expect(formatWeight(12, 'en')).toBe('12')
    expect(formatWeight(12.5, 'en')).toBe('12.5')
    expect(formatWeight(12.5, 'sv')).toBe('12,5')
  })
})
