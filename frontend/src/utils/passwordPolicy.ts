export const MIN_PASSWORD_LENGTH = 12
export const PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE = 'Use a password of no more than 72 UTF-8 bytes.'

export function fitsBcryptPasswordByteLimit(password: string): boolean {
  return new TextEncoder().encode(password).length <= 72
}
