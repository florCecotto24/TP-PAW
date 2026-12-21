import { useEffect, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Button, Form } from 'react-bootstrap';
import { paths } from '../../routes/paths';
import type { ForgotStep, PasswordResetPatch } from './types';
import { ApiError } from '../../api/client';
import { useClientConfig } from '../../api/clientConfig';
import { apiErrorMessage, isRejectedCode } from './errorMessage';
import { requestPasswordResetCode, resetPasswordAndSignIn } from './accountCodes';
import {
  validatePassword,
  validatePasswordConfirm,
} from './passwordValidation';
import { PasswordField } from '../../components/ryden';
import { consumeReturnTo, readFromState, rememberReturnTo } from './returnTo';

// /forgot-password, two steps on one page:
//   1) POST /users {email} with the password-reset type asks for the mailed code (the current password keeps
//      working). The answer is the same whether or not the email has an account.
//   2) Basic email:code finds the account's URN, and PATCH {password, passwordConfirm} on it with the same
//      Basic consumes the code and sets the new one; then the user is signed in with the new password.
export default function ForgotResetPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const emailFromLogin = (location.state as { email?: string } | null)?.email;
  const from = readFromState(location.state);
  const fromState = from ? { from } : undefined;

  // The reset mail links to ?step=reset; the email is never in the URL.
  const step: ForgotStep = params.get('step') === 'reset' ? 'reset' : 'request';

  const setStep = (nextStep: ForgotStep) => {
    const next = new URLSearchParams(params);
    if (nextStep === 'reset') next.set('step', 'reset');
    else next.delete('step');
    setParams(next);
  };

  const [email, setEmail] = useState(emailFromLogin ?? '');
  const [resetCode, setResetCode] = useState('');
  const [password, setPassword] = useState('');
  const [passwordConfirm, setPasswordConfirm] = useState('');

  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [codeRejected, setCodeRejected] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);

  const limits = useClientConfig().user;

  useEffect(() => {
    document.body.classList.add('auth-page');
    return () => document.body.classList.remove('auth-page');
  }, []);

  function passwordErrorMessage(code: ReturnType<typeof validatePassword>): string | null {
    if (code === 'tooShort') {
      return t('auth.register.passwordTooShort', { count: limits.registrationPasswordMinLength });
    }
    if (code === 'tooLong') {
      return t('auth.register.passwordTooLong', { count: limits.registrationPasswordMaxLength });
    }
    return null;
  }

  function applyPasswordValidation(value: string): boolean {
    const msg = passwordErrorMessage(validatePassword(value));
    setFieldErrors((prev) => {
      const next = { ...prev };
      if (msg) next.password = msg;
      else delete next.password;
      return next;
    });
    return msg == null;
  }

  function applyPasswordConfirmValidation(pwd: string, confirm: string): boolean {
    const msg = validatePasswordConfirm(pwd, confirm) ? t('validation.passwordMismatch') : null;
    setFieldErrors((prev) => {
      const next = { ...prev };
      if (msg) next.passwordConfirm = msg;
      else delete next.passwordConfirm;
      return next;
    });
    return msg == null;
  }

  async function onRequest(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setInfo(null);

    setSubmitting(true);
    try {
      await requestPasswordResetCode(email.trim());
      rememberReturnTo(from);
      setInfo(t('auth.forgot.sent', { minutes: limits.otpCodeTtlMinutes }));
    } catch (err) {
      setError(apiErrorMessage(t, err));
    } finally {
      setSubmitting(false);
    }
  }

  async function onReset(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setInfo(null);
    setCodeRejected(false);

    const passwordOk = applyPasswordValidation(password);
    const confirmOk = applyPasswordConfirmValidation(password, passwordConfirm);
    if (!passwordOk || !confirmOk) {
      document.getElementById(passwordOk ? 'passwordConfirm' : 'password')?.focus();
      return;
    }
    if (!email.trim() || !resetCode.trim()) {
      setError(t('auth.forgot.missingUser'));
      return;
    }

    const trimmedEmail = email.trim();

    setSubmitting(true);
    try {
      const body: PasswordResetPatch = { password, passwordConfirm };
      await resetPasswordAndSignIn(trimmedEmail, resetCode.trim(), body);
      const remembered = consumeReturnTo();
      navigate(from ?? remembered ?? paths.home, { replace: true });
    } catch (err) {
      // For an account without a password, the API answers a wrong code with password_reset_required.
      if (isRejectedCode(err) || (err instanceof ApiError && err.code === 'password_reset_required')) {
        setCodeRejected(true);
        setError(t('error.byCode.user.passwordReset.codeInvalid'));
      } else {
        setError(apiErrorMessage(t, err));
      }
    } finally {
      setSubmitting(false);
    }
  }

  function askForAnotherCode() {
    setStep('request');
    setError(null);
    setCodeRejected(false);
    setResetCode('');
  }

  const isReset = step === 'reset';

  return (
    <div className="auth-page__shell auth-page__shell--simple auth-page__shell--tall-form">
      <div className="auth-page__main">
        <div className="auth-page__card-wrap auth-page__card-wrap--wide">
          <div className="bg-white rounded-4 shadow-sm p-4 p-md-5">
            <h1 className="h4 mb-3">{t('auth.forgot.title')}</h1>
            <p className="text-muted small mb-4">
              {isReset ? t('auth.forgot.resetIntro') : t('auth.forgot.intro')}
            </p>

            {error && (
              <Alert variant="danger" role="alert">
                {error}
                {codeRejected && (
                  <>
                    {' '}
                    <button
                      type="button"
                      className="btn btn-link alert-link p-0 align-baseline"
                      onClick={askForAnotherCode}
                    >
                      {t('auth.forgot.askAnother')}
                    </button>
                  </>
                )}
              </Alert>
            )}
            {info && (
              <Alert variant="info" role="status">
                {info}{' '}
                {t('auth.forgot.verifyFirst')}{' '}
                <Link to={paths.verifyEmail} state={{ email: email.trim(), ...fromState }} className="alert-link">
                  {t('auth.forgot.verifyFirstLink')}
                </Link>
              </Alert>
            )}

            {step === 'request' && (
              <>
                <Form onSubmit={onRequest} className="needs-validation" noValidate>
                  <Form.Group className="mb-4" controlId="email">
                    <Form.Label>{t('auth.forgot.email')}</Form.Label>
                    <Form.Control
                      type="email"
                      value={email}
                      autoComplete="email"
                      onChange={(e) => setEmail(e.target.value)}
                      required
                    />
                  </Form.Group>
                  <Button type="submit" variant="primary" className="w-100" disabled={submitting}>
                    {submitting ? t('auth.forgot.submitting') : t('auth.forgot.submit')}
                  </Button>
                </Form>
                {info && (
                  <Button
                    type="button"
                    variant="outline-secondary"
                    className="w-100 mt-2"
                    onClick={() => {
                      setStep('reset');
                      setInfo(null);
                    }}
                  >
                    {t('auth.forgot.haveCode')}
                  </Button>
                )}
              </>
            )}

            {step === 'reset' && (
              <Form onSubmit={onReset} className="needs-validation" noValidate>
                <Form.Group className="mb-3" controlId="emailReset">
                  <Form.Label>{t('auth.forgot.email')}</Form.Label>
                  <Form.Control
                    type="email"
                    value={email}
                    autoComplete="email"
                    onChange={(e) => setEmail(e.target.value)}
                    required
                  />
                </Form.Group>
                <Form.Group className="mb-3" controlId="code">
                  <Form.Label>{t('auth.forgot.code')}</Form.Label>
                  <Form.Control
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    placeholder="000000"
                    value={resetCode}
                    onChange={(e) => setResetCode(e.target.value)}
                    required
                  />
                </Form.Group>
                <Form.Group className="mb-3" controlId="password">
                  <Form.Label>{t('auth.forgot.newPassword')}</Form.Label>
                  <PasswordField
                    id="password"
                    value={password}
                    onChange={(v) => {
                      setPassword(v);
                      applyPasswordValidation(v);
                      if (passwordConfirm) applyPasswordConfirmValidation(v, passwordConfirm);
                    }}
                    autoComplete="new-password"
                    isInvalid={!!fieldErrors.password}
                    required
                  />
                  {fieldErrors.password ? (
                    <div className="text-danger small d-block mt-1">{fieldErrors.password}</div>
                  ) : (
                    <Form.Text className="text-muted">
                      {t('auth.register.passwordHint', {
                        min: limits.registrationPasswordMinLength,
                        max: limits.registrationPasswordMaxLength,
                      })}
                    </Form.Text>
                  )}
                </Form.Group>
                <Form.Group className="mb-4" controlId="passwordConfirm">
                  <Form.Label>{t('auth.forgot.confirmPassword')}</Form.Label>
                  <PasswordField
                    id="passwordConfirm"
                    value={passwordConfirm}
                    onChange={(v) => {
                      setPasswordConfirm(v);
                      applyPasswordConfirmValidation(password, v);
                    }}
                    autoComplete="new-password"
                    isInvalid={!!fieldErrors.passwordConfirm}
                    required
                  />
                  {fieldErrors.passwordConfirm ? (
                    <div className="text-danger small d-block mt-1">{fieldErrors.passwordConfirm}</div>
                  ) : null}
                </Form.Group>
                <Button type="submit" variant="primary" className="w-100" disabled={submitting}>
                  {submitting ? t('auth.forgot.resetting') : t('auth.forgot.reset')}
                </Button>
              </Form>
            )}

            <p className="text-center mt-3 small">
              <Link to={paths.login} state={fromState}>{t('auth.forgot.back')}</Link>
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
