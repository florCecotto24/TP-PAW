import { getCollectionPath } from '../../api/apiDiscovery';
import { MediaTypes } from '../../api/mediaTypes';
import type { UserDto } from '../../api/types';
import { sessionClient } from '../../session/sessionStore';
import type { PasswordResetCodeRequest, VerificationCodeRequest } from './types';

/** URN (`links.self`) of the account with this email, from `GET /users?email=`; null when none. */
export async function findUserUriByEmail(email: string): Promise<string | null> {
  const res = await sessionClient.get<UserDto[] | undefined>(getCollectionPath('users'), {
    accept: MediaTypes.user,
    query: { email },
    anonymous: true,
    conditionalGet: false,
  });
  return res.data?.[0]?.links?.self ?? null;
}

/**
 * Asks for a password-reset code: `PATCH {"password": null}` on the user, no session.
 *
 * The password is not erased: the current one keeps working until the mailed code is used.
 */
export async function requestPasswordResetCode(userUri: string): Promise<void> {
  const body: PasswordResetCodeRequest = { password: null };
  await sessionClient.patch(userUri, body, { contentType: MediaTypes.user, anonymous: true });
}

/** Asks for a new email-verification code: `PATCH {"emailVerified": false}` on the user, no session. */
export async function requestVerificationCode(userUri: string): Promise<void> {
  const body: VerificationCodeRequest = { emailVerified: false };
  await sessionClient.patch(userUri, body, { contentType: MediaTypes.user, anonymous: true });
}
