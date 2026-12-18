import { getCollectionPath } from '../../api/apiDiscovery';
import { encodeBase64 } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import type { UserDto } from '../../api/types';
import { sessionClient, useSessionStore } from '../../session/sessionStore';
import type { PasswordResetCodeRequest, PasswordResetPatch, VerificationCodeRequest } from './types';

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

/**
 * Sets the new password with the mailed code (`PATCH` with `Basic email:code`), then signs in with it.
 *
 * The code grants that one PATCH and no tokens, so the session comes from a normal login
 * (errores-entregas.md:189: after a reset the user stays signed in).
 */
export async function resetPasswordAndSignIn(
  userUri: string,
  email: string,
  code: string,
  body: PasswordResetPatch,
): Promise<void> {
  try {
    await sessionClient.patch(userUri, body, {
      accept: MediaTypes.user,
      contentType: MediaTypes.user,
      anonymous: true,
      authorization: `Basic ${encodeBase64(`${email}:${code}`)}`,
    });
  } catch (err) {
    // The answer's Link rel="authenticated-user" may already be in the store: a failed reset leaves no session.
    useSessionStore.getState().logout();
    throw err;
  }
  await useSessionStore.getState().login(email, body.password);
}
