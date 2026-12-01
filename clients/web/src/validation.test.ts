import { describe, expect, it } from 'vitest'
import { EMAIL, passwordChecks, USERNAME } from './validation'

describe('registration rules', () => {
  it('accepts the user names that MS-01 accepts', () => {
    expect(USERNAME.test('patient.demo1')).toBe(true)
    expect(USERNAME.test('ab')).toBe(false)
    expect(USERNAME.test('1patient')).toBe(false)
    expect(USERNAME.test('a'.repeat(21))).toBe(false)
  })

  it('accepts ordinary email addresses only', () => {
    expect(EMAIL.test('someone+patient1@example.com')).toBe(true)
    expect(EMAIL.test('someone@localhost')).toBe(false)
    expect(EMAIL.test('some one@example.com')).toBe(false)
  })

  it('checks length, variety and the user name in the password', () => {
    expect(passwordChecks('Synthetic-Pass-2026', 'paciente1')).toEqual({
      length: true, variety: true, noUsername: true,
    })
    expect(passwordChecks('short1A', 'x')).toMatchObject({ length: false })
    expect(passwordChecks('alllowercase', 'x')).toMatchObject({ variety: false })
    expect(passwordChecks('Paciente1-Pass', 'paciente1')).toMatchObject({ noUsername: false })
  })
})
