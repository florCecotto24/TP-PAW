import { useEffect, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Alert, Button, Form } from 'react-bootstrap';
import { ApiError } from '../../api/client';
import { useSessionStore } from '../../session/sessionStore';
import { apiErrorMessage } from '../../api/apiErrorMessage';
import { paths } from '../../routes/paths';
import { PasswordField } from '../../components/ryden';
import { readFromState } from './returnTo';

// /login: signs in with email + password through useSessionStore.login (Basic → tokens,
// no /login endpoint). Once signed in it navigates back to the original route (or "/").
export default function LoginPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const location = useLocation();
  const login = useSessionStore((s) => s.login);
  const status = useSessionStore((s) => s.status);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [resetEmail, setResetEmail] = useState<string | null>(null);
  const [verifyEmail, setVerifyEmail] = useState<string | null>(null);

  const submitting = status === 'authenticating';
  const from = readFromState(location.state);
  const redirectTo = from ?? '/';
  // Signing up or verifying from here still ends where the user was.
  const fromState = from ? { from } : undefined;

  // `body.auth-page`: fits the form in the viewport
  // (it scrolls only inside `.auth-page__main` on very small screens).
  useEffect(() => {
    document.body.classList.add('auth-page');
    return () => document.body.classList.remove('auth-page');
  }, []);

  // Already signed in (e.g. the session came back while RequireAuth had sent us here): go where we were.
  useEffect(() => {
    if (status === 'authenticated') navigate(redirectTo, { replace: true });
  }, [status, redirectTo, navigate]);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setResetEmail(null);
    setVerifyEmail(null);
    try {
      await login(email, password);
      navigate(redirectTo, { replace: true });
    } catch (err) {
      // The store leaves status==='error'; except for these two cases, show a generic auth message.
      const resetRequired = err instanceof ApiError && err.code === 'password_reset_required';
      const rateLimited = err instanceof ApiError && err.status === 429;
      if (resetRequired) setResetEmail(email.trim());
      // An unverified account gets the same rejection as a wrong password, so every rejection offers to verify.
      if (err instanceof ApiError && err.code === 'invalid_credentials') setVerifyEmail(email.trim());
      setError(resetRequired || rateLimited ? apiErrorMessage(t, err) : t('auth.login.failed'));
    }
  }

  return (
    <div className="auth-page__shell">
      <div className="auth-page__brand">
        <Link to="/" className="text-decoration-none">
          <span className="auth-page__logo">{t('app.name')}</span>
        </Link>
      </div>
      <div className="auth-page__main">
        <div className="auth-page__card-wrap">
          <div className="ry-glass-flat rounded-4 p-4 p-md-5">
            <h1 className="h4 mb-4">{t('auth.login.title')}</h1>

            {(error || status === 'error') && (
              <Alert variant="danger" role="alert">
                {error ?? t('auth.login.failed')}
                {resetEmail !== null && (
                  <>
                    {' '}
                    <Link to={paths.forgotPassword} state={{ email: resetEmail, ...fromState }} className="alert-link">
                      {t('auth.login.resetPasswordLink')}
                    </Link>
                  </>
                )}
                {verifyEmail !== null && (
                  <>
                    {' '}
                    {t('auth.login.notVerifiedYet')}{' '}
                    <Link to={paths.verifyEmail} state={{ email: verifyEmail, ...fromState }} className="alert-link">
                      {t('auth.login.verifyNow')}
                    </Link>
                  </>
                )}
              </Alert>
            )}

            <Form onSubmit={onSubmit}>
              <Form.Group className="mb-3" controlId="email">
                <Form.Label>{t('auth.login.email')}</Form.Label>
                <Form.Control
                  type="email"
                  value={email}
                  autoComplete="username"
                  onChange={(e) => setEmail(e.target.value)}
                  required
                />
              </Form.Group>
              <Form.Group className="mb-3" controlId="password">
                <div className="d-flex justify-content-between align-items-baseline mb-1">
                  <Form.Label className="mb-0">{t('auth.login.password')}</Form.Label>
                  <Link to={paths.forgotPassword} state={fromState} className="small text-muted">
                    {t('auth.login.forgotPassword')}
                  </Link>
                </div>
                <PasswordField
                  id="password"
                  value={password}
                  onChange={setPassword}
                  autoComplete="current-password"
                  required
                />
              </Form.Group>
              <Button type="submit" variant="primary" className="w-100" disabled={submitting}>
                {submitting ? t('auth.login.submitting') : t('auth.login.submit')}
              </Button>
            </Form>

            <p className="text-center text-muted small mt-4 mb-0">
              {t('auth.login.noAccount')}{' '}
              <Link to={paths.register} state={fromState}>{t('auth.register.submit')}</Link>
            </p>
            <p className="text-center mt-2">
              <Link to={paths.verifyEmail} state={fromState} className="text-muted small">
                {t('auth.login.verifyEmailLink')}
              </Link>
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
