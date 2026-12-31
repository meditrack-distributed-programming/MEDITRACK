// The same rules as MS-01; Active Directory still has the final word on the password
export const USERNAME = /^[a-z][a-z0-9._-]{2,19}$/
// Letters of any language, spaces, apostrophes, dots and hyphens, as MS-01 accepts
export const NAME = /^\p{L}[\p{L} .'-]{0,63}$/u
export const EMAIL = /^[^@\s]{1,64}@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+$/
// The identity card (cédula) has 10 digits, as MS-11 stores it
export const NATIONAL_ID = /^[0-9]{10}$/

export function passwordChecks(password: string, username: string) {
  const kinds = [/[A-Z]/, /[a-z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((kind) => kind.test(password)).length
  return {
    length: password.length >= 8 && password.length <= 128,
    variety: kinds >= 3,
    noUsername: password.length > 0 && (!username || !password.toLowerCase().includes(username)),
  }
}
