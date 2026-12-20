import { getCollectionPath } from '../../api/apiDiscovery';
import { encodeBase64 } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient, useSessionStore } from '../../session/sessionStore';
import type { AccountCodeRequest, PasswordResetPatch } from './types';

/**
 * Asks for a password-reset code: `POST /users` with the password-reset type, no session.
 *
 * The answer is always 204, whether or not the email has an account, so the page shows the same message.
 * The password is not erased: the current one keeps working until the mailed code is used.
 */
export async function requestPasswordResetCode(email: string): Promise<void> {
  const body: AccountCodeRequest = { email };
  await sessionClient.post(getCollectionPath('users'), body, {
    contentType: MediaTypes.userPasswordReset,
    anonymous: true,
  });
}

/** Asks for a new email-verification code: `POST /users` with the verification-code type, always 204. */
export async function requestVerificationCode(email: string): Promise<void> {
  const body: AccountCodeRequest = { email };
  await sessionClient.post(getCollectionPath('users'), body, {
    contentType: MediaTypes.userVerificationCode,
    anonymous: true,
  });
}

/**
 * Sets the new password with the mailed code, then signs in with it.
 *
 * `Basic email:code` on the API root answers the account's URN in `Link rel="authenticated-user"` and no
 * tokens; the same Basic on `PATCH` of that URN consumes the code. The session comes from a normal login
 * afterwards (errores-entregas.md:189: after a reset the user stays signed in).
 */
export async function resetPasswordAndSignIn(
  email: string,
  code: string,
  body: PasswordResetPatch,
): Promise<void> {
  try {
    await sessionClient.loginBasic(email, code);
    const userUri = useSessionStore.getState().currentUserUri;
    if (!userUri) throw new Error('reset.missingUser');
    await sessionClient.patch(userUri, body, {
      accept: MediaTypes.user,
      contentType: MediaTypes.user,
      anonymous: true,
      authorization: `Basic ${encodeBase64(`${email}:${code}`)}`,
    });
  } catch (err) {
    // The probe left the account's URN in the store: a failed reset leaves no session.
    useSessionStore.getState().logout();
    throw err;
  }
  await useSessionStore.getState().login(email, body.password);
}
