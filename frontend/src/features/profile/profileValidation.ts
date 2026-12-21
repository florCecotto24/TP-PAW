import type { ProfileFormValues, UserDto, UserPatchDto } from './types';

/** Keeps digits and '+' only, truncated to the configured maximum length. */
export function sanitizePhone(raw: string, maxLength: number): string {
  return raw.replace(/[^0-9+]/g, '').slice(0, maxLength);
}

/** Validates optional phone number syntax and maximum length. */
export function validatePhone(raw: string, maxLength: number): 'invalid' | null {
  const phone = raw.trim();
  if (!phone) return null;
  if (!/^[0-9+]+$/.test(phone) || phone.length > maxLength) {
    return 'invalid';
  }
  return null;
}

/** Rejects birth dates after today's wall-zone date (YYYY-MM-DD). */
export function validateBirthDate(raw: string, todayYmd: string): 'future' | null {
  if (raw && raw > todayYmd) {
    return 'future';
  }
  return null;
}

/** Validates an optional CBU as an exact-length numeric string. */
export function validateCbu(raw: string, requiredDigits: number): 'invalid' | null {
  const cbu = raw.trim();
  if (cbu && !new RegExp(`^\\d{${requiredDigits}}$`).test(cbu)) {
    return 'invalid';
  }
  return null;
}

/** Builds a minimal PATCH payload containing only fields modified from the original profile. */
export function diffProfilePatch(original: UserDto, form: ProfileFormValues): UserPatchDto {
  const patch: UserPatchDto = {};
  if (form.forename !== (original.forename ?? '')) patch.forename = form.forename;
  if (form.surname !== (original.surname ?? '')) patch.surname = form.surname;
  if (form.phoneNumber !== (original.phoneNumber ?? '')) patch.phoneNumber = form.phoneNumber;
  if (form.birthDate !== (original.birthDate ?? '')) patch.birthDate = form.birthDate;
  if (form.about !== (original.about ?? '')) patch.about = form.about;
  if (form.cbu !== (original.cbu ?? '')) patch.cbu = form.cbu;
  return patch;
}
