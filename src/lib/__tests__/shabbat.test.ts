import { fridayHours, walkMinutes } from '../shabbat'

describe('fridayHours', () => {
  it('reads OSM strings', () => {
    expect(fridayHours('Mo-Th 07:45-19:45; Fr 07:45-14:30; Sa off; Su 08:30-19:45')).toBe('07:45-14:30')
    expect(fridayHours('Mo-Fr 08:00-18:00; Sa off')).toBe('08:00-18:00')
    expect(fridayHours('Su-Th 11:00-22:00; Fr off')).toBe('closed')
    expect(fridayHours('Su,Tu-Th 10:00-20:00')).toBeNull()
    expect(fridayHours('Fr-Mo 09:00-12:00')).toBe('09:00-12:00')
    expect(fridayHours('Mo-Su 08:00-20:00; Fr 08:00-13:00')).toBe('08:00-13:00')
    expect(fridayHours('24/7')).toBe('24/7')
    expect(fridayHours('call ahead')).toBeNull()
  })
  it('reads the day object', () => {
    expect(fridayHours({ friday: { open: '08:00', close: '13:00' } })).toBe('08:00-13:00')
    expect(fridayHours({ friday: { closed: true } })).toBe('closed')
    expect(fridayHours({ sunday: { open: '08:00', close: '13:00' } })).toBeNull()
    expect(fridayHours(null)).toBeNull()
  })
})

describe('walkMinutes', () => {
  it('is about 1.3x the straight line at 80 m a minute', () => {
    expect(walkMinutes(800)).toBe(13)
    expect(walkMinutes(10)).toBe(1)
  })
})
