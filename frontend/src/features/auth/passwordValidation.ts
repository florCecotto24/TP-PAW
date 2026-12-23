import { getClientConfig } from '../../api/clientConfig';

function registrationPasswordLimits() {
  return getClientConfig().user;
}

/** Length rules only ({@code RegistrationPasswordRulesValidator} on password). */
export function validatePassword(password: string): 'tooShort' | 'tooLong' | null {
  const { registrationPasswordMinLength: min, registrationPasswordMaxLength: max } =
    registrationPasswordLimits();
  if (password.trim() === '' || password.length < min) return 'tooShort';
  if (new TextEncoder().encode(password).length > max) return 'tooLong';
  return null;
}

export function validatePasswordConfirm(
  password: string,
  passwordConfirm: string,
): 'mismatch' | null {
  if (password !== passwordConfirm) return 'mismatch';
  return null;
}
