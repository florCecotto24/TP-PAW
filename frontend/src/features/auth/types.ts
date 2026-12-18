// Tipos locales del área AUTH.

/** Estado del formulario de login. */
export interface LoginForm {
  email: string;
  password: string;
}

/** Estado del formulario de registro (espeja UserCreateDto del contrato). */
export interface RegisterForm {
  email: string;
  forename: string;
  surname: string;
  password: string;
  passwordConfirm: string;
}

/** `PATCH /users/{id}` body that asks for a password-reset code; it does not erase the password. */
export interface PasswordResetCodeRequest {
  password: null;
}

/** `PATCH /users/{id}` body that asks for a new email-verification code. */
export interface VerificationCodeRequest {
  emailVerified: false;
}

/**
 * Cuerpo del PATCH /users/{id} para completar reset.
 * El OTP viaja en Authorization: Basic email:otp (no en el JSON).
 */
export interface PasswordResetPatch {
  password: string;
  passwordConfirm: string;
}

/** Pasos del flujo de recuperación de clave (dos pasos, una sola página). */
export type ForgotStep = 'request' | 'reset';
