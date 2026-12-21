import { useMemo, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Button, Form } from 'react-bootstrap';
import { useClientConfig } from '../../api/clientConfig';
import { hrefToRelativeApiPath } from '../../api/uri';
import { useSessionStore } from '../../session/sessionStore';
import { apiErrorMessage, isRejectedCode } from './errorMessage';
import { paths } from '../../routes/paths';
import { findUserUriByEmail, requestVerificationCode } from './accountCodes';
import { consumeReturnTo, readFromState } from './returnTo';

/** Accepts only a same-origin user URN (`/users/{id}`) from the query string before PATCHing it. */
function isTrustedUserUri(userUri: string): boolean {
  const trimmed = userUri.trim();
  if (!trimmed) return false;
  if (/^[a-z][a-z0-9+.-]*:/i.test(trimmed) && !/^https?:\/\//i.test(trimmed)) {
    return false;
  }
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
    if (typeof window === 'undefined') return false;
    try {
      if (new URL(trimmed).origin !== window.location.origin) return false;
    } catch {
      return false;
    }
  }
  try {
    const path = hrefToRelativeApiPath(trimmed);
    return /^\/users\/\d+$/.test(path);
  } catch {
    return false;
  }
}

// /verify-email: POST /users mails a code. Verifying is Basic email:code (the code acts as the
// password; the backend consumes it and marks the email verified). Resending is
// PATCH {"emailVerified": false} on the user: links.self of the registration 201, or GET /users?email=.
export default function VerifyEmailPage() {
  const { t } = useTranslation();
  const { otpCodeTtlMinutes } = useClientConfig().user;
  const navigate = useNavigate();
  const login = useSessionStore((s) => s.login);
  const [params] = useSearchParams();
  const location = useLocation();

  const rawUserUri = params.get('userUri');
  const registeredUserPath = useMemo(() => {
    if (!rawUserUri || !isTrustedUserUri(rawUserUri)) return null;
    try {
      return hrefToRelativeApiPath(rawUserUri);
    } catch {
      return null;
    }
  }, [rawUserUri]);
  const emailFromReset = (location.state as { email?: string } | null)?.email;
  const emailFromLink = params.get('email') ?? emailFromReset ?? '';
  const [email, setEmail] = useState(emailFromLink);

  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [resending, setResending] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setInfo(null);

    if (!email.trim()) {
      setError(t('auth.verify.missingUser'));
      return;
    }

    setSubmitting(true);
    try {
      await login(email.trim(), code.trim());
      // Always consume the stored path, so a stale one never applies to a later sign-in.
      const remembered = consumeReturnTo();
      navigate(readFromState(location.state) ?? remembered ?? paths.home, { replace: true });
    } catch (err) {
      setError(isRejectedCode(err) ? t('error.byCode.user.verification.codeInvalid') : apiErrorMessage(t, err));
    } finally {
      setSubmitting(false);
    }
  }

  async function onResend() {
    setError(null);
    setInfo(null);

    const trimmedEmail = email.trim();
    if (!trimmedEmail) {
      setError(t('auth.verify.missingUser'));
      return;
    }

    setResending(true);
    try {
      // The registration URN belongs to the email it came with; another email is looked up.
      const userUri =
        registeredUserPath && trimmedEmail === emailFromLink.trim()
          ? registeredUserPath
          : await findUserUriByEmail(trimmedEmail);
      if (!userUri) {
        setError(t('auth.verify.unknownEmail'));
        return;
      }
      await requestVerificationCode(userUri);
      setInfo(t('auth.verify.resent', { minutes: otpCodeTtlMinutes }));
    } catch (err) {
      setError(apiErrorMessage(t, err));
    } finally {
      setResending(false);
    }
  }

  return (
    <div className="auth-page__shell auth-page__shell--simple auth-page__shell--tall-form">
      <div className="auth-page__main">
        <div className="auth-page__card-wrap auth-page__card-wrap--wide">
          <div className="bg-white rounded-4 shadow-sm p-4 p-md-5">
            <h1 className="h4 mb-3">{t('auth.verify.title')}</h1>
            <p className="text-muted small mb-4">{t('auth.verify.intro')}</p>

            {emailFromLink && (
              <p>{t(emailFromReset ? 'auth.verify.askForCode' : 'auth.verify.sentTo', { email: emailFromLink, minutes: otpCodeTtlMinutes })}</p>
            )}

            {error && (
              <Alert variant="danger" role="alert">
                {error}
              </Alert>
            )}
            {info && (
              <Alert variant="success" role="status">
                {info}
              </Alert>
            )}

            <Form onSubmit={onSubmit} className="needs-validation">
              {!emailFromLink && (
                <Form.Group className="mb-3" controlId="email">
                  <Form.Label>{t('auth.verify.email')}</Form.Label>
                  <Form.Control
                    type="email"
                    value={email}
                    autoComplete="email"
                    onChange={(e) => setEmail(e.target.value)}
                    required
                  />
                </Form.Group>
              )}
              <Form.Group className="mb-3" controlId="code">
                <Form.Label>{t('auth.verify.code')}</Form.Label>
                <Form.Control
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  placeholder="000000"
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  required
                />
              </Form.Group>
              <Button
                type="submit"
                variant="primary"
                className="w-100 mb-2"
                disabled={submitting || !email.trim()}
              >
                {submitting ? t('auth.verify.submitting') : t('auth.verify.submit')}
              </Button>
            </Form>

            <Button
              type="button"
              variant="outline-secondary"
              className="w-100 mb-3"
              onClick={onResend}
              disabled={resending || !email.trim()}
            >
              {resending ? t('auth.verify.resending') : t('auth.verify.resend')}
            </Button>

            <p className="text-center mt-3 small mb-1">
              <span className="text-muted">{t('auth.verify.alreadyVerified')}</span>
              <Link className="ms-1" to={paths.login}>
                {t('auth.login.submit')}
              </Link>
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
