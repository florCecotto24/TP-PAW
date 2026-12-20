// Local types of the AUTH feature.

/** Login form state. */
export interface LoginForm {
  email: string;
  password: string;
}

/** Sign-up form state (mirrors the contract's UserCreateDto). */
export interface RegisterForm {
  email: string;
  forename: string;
  surname: string;
  password: string;
  passwordConfirm: string;
}

/** `POST /users` body of the two code requests (password reset, new verification code). */
export interface AccountCodeRequest {
  email: string;
}

/**
 * Body of PATCH /users/{id} that completes a password reset.
 * The OTP travels in Authorization: Basic email:otp (not in the JSON).
 */
export interface PasswordResetPatch {
  password: string;
  passwordConfirm: string;
}

/** Steps of the password-recovery flow (two steps, one page). */
export type ForgotStep = 'request' | 'reset';
