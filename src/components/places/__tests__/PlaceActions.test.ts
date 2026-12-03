import { whatsappNumber, websiteUrl } from '../PlaceActions'

describe('whatsappNumber', () => {
  it('takes international numbers', () => {
    expect(whatsappNumber('+32 3 218 79 62')).toBe('3232187962')
    expect(whatsappNumber('0044 (20) 7123-4567')).toBe('442071234567')
    expect(whatsappNumber('+3232187962')).toBe('3232187962')
  })
  it('skips numbers without a country code, and nothing', () => {
    expect(whatsappNumber('03 218 79 62')).toBeNull()
    expect(whatsappNumber('(305) 555-1234')).toBeNull()
    expect(whatsappNumber('+12')).toBeNull()
    expect(whatsappNumber(null)).toBeNull()
  })
})

describe('websiteUrl', () => {
  it('adds https when missing', () => {
    expect(websiteUrl('hershkatz.be')).toBe('https://hershkatz.be')
    expect(websiteUrl(' http://a.com ')).toBe('http://a.com')
    expect(websiteUrl('')).toBeNull()
  })
})
