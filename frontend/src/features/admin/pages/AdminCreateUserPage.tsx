import { useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router-dom';
import { Alert, Button, Form } from 'react-bootstrap';
import { ApiError } from '../../../api/client';
import { useClientConfig } from '../../../api/clientConfig';
import { BreadcrumbTrail } from '../../../components/ryden';
import { paths } from '../../../routes/paths';
import { createAdminUser } from '../api';
import { useAdminErrorMessage } from '../useAdminErrorMessage';

const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+$/;
const FIELDS = ['forename', 'surname', 'email'] as const;

/** Alta de un admin pre-verificado; el invitee define la contraseña con el OTP de reset. */
export default function AdminCreateUserPage() {
  const { t } = useTranslation();
  const errorMessage = useAdminErrorMessage();
  const userLimits = useClientConfig().user;

  const [forename, setForename] = useState('');
  const [surname, setSurname] = useState('');
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    const errors: Record<string, string> = {};
    if (!forename.trim()) errors.forename = t('admin.createAdmin.errors.forenameRequired');
    if (!surname.trim()) errors.surname = t('admin.createAdmin.errors.surnameRequired');
    if (!email.trim()) errors.email = t('admin.createAdmin.errors.emailRequired');
    else if (!EMAIL_SHAPE.test(email.trim())) errors.email = t('admin.createAdmin.errors.emailInvalid');
    setFieldErrors(errors);
    const firstInvalid = FIELDS.find((key) => errors[key]);
    if (firstInvalid) {
      document.getElementById(firstInvalid)?.focus();
      return;
    }

    setSubmitting(true);
    try {
      await createAdminUser({ forename: forename.trim(), surname: surname.trim(), email: email.trim() });
      setSuccess(t('admin.createAdmin.success', { email: email.trim() }));
      setForename('');
      setSurname('');
      setEmail('');
    } catch (err) {
      if (err instanceof ApiError && err.body?.errors?.length) {
        const byField: Record<string, string> = {};
        for (const fe of err.body.errors) byField[fe.field] = fe.message;
        setFieldErrors(byField);
      } else if (
        err instanceof ApiError &&
        (err.code === 'user.email.alreadyExists' || err.status === 409)
      ) {
        setError(t('admin.createAdmin.emailTaken'));
      } else {
        setError(errorMessage(err));
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <>
      <div className="mt-4 mb-3">
        <BreadcrumbTrail
          homeLabel={t('admin.panel.title')}
          homeHref={paths.admin.panel}
          midLabel={t('admin.users.title')}
          midHref={paths.admin.users}
          currentLabel={t('admin.createAdmin.title')}
        />
      </div>

      <div className="mx-auto" style={{ maxWidth: 520 }}>
        <h1 className="h3 fw-bold mb-4">{t('admin.createAdmin.title')}</h1>

        {success && (
          <Alert variant="success" role="status">
            {success}
          </Alert>
        )}
        {error && (
          <Alert variant="danger" role="alert">
            {error}
          </Alert>
        )}

        <div className="card ry-glass-flat rounded-4">
          <div className="card-body p-4">
            <Form onSubmit={onSubmit} noValidate>
              <Form.Group className="mb-3" controlId="forename">
                <Form.Label className="fw-semibold">{t('admin.createAdmin.forename')}</Form.Label>
                <Form.Control
                  className="rounded-3"
                  value={forename}
                  autoComplete="given-name"
                  maxLength={userLimits.displayNamePartMaxLength}
                  onChange={(e) => setForename(e.target.value)}
                  isInvalid={!!fieldErrors.forename}
                />
                {fieldErrors.forename ? (
                  <div className="text-danger small d-block mt-1">{fieldErrors.forename}</div>
                ) : null}
              </Form.Group>
              <Form.Group className="mb-3" controlId="surname">
                <Form.Label className="fw-semibold">{t('admin.createAdmin.surname')}</Form.Label>
                <Form.Control
                  className="rounded-3"
                  value={surname}
                  autoComplete="family-name"
                  maxLength={userLimits.displayNamePartMaxLength}
                  onChange={(e) => setSurname(e.target.value)}
                  isInvalid={!!fieldErrors.surname}
                />
                {fieldErrors.surname ? (
                  <div className="text-danger small d-block mt-1">{fieldErrors.surname}</div>
                ) : null}
              </Form.Group>
              <Form.Group className="mb-4" controlId="email">
                <Form.Label className="fw-semibold">{t('admin.createAdmin.email')}</Form.Label>
                <Form.Control
                  type="email"
                  className="rounded-3"
                  value={email}
                  autoComplete="email"
                  maxLength={userLimits.registrationEmailMaxLength}
                  onChange={(e) => setEmail(e.target.value)}
                  isInvalid={!!fieldErrors.email}
                />
                {fieldErrors.email ? (
                  <div className="text-danger small d-block mt-1">{fieldErrors.email}</div>
                ) : null}
              </Form.Group>
              <div className="d-flex gap-2">
                <Button type="submit" variant="primary" className="rounded-3 flex-grow-1" disabled={submitting}>
                  {submitting ? t('admin.createAdmin.submitting') : t('admin.createAdmin.submit')}
                </Button>
                <Link to={paths.admin.users} className="btn btn-light border rounded-3">
                  {t('admin.createAdmin.cancel')}
                </Link>
              </div>
            </Form>
          </div>
        </div>
      </div>
    </>
  );
}
