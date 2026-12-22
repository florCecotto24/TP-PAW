import { useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button, Form } from 'react-bootstrap';
import { useMutation } from '@tanstack/react-query';
import { useClientConfig } from '../../../api/clientConfig';
import { ApiError } from '../../../api/client';
import { useSessionStore } from '../../../session/sessionStore';
import { apiErrorMessage } from '../../../api/apiErrorMessage';
import { validatePassword, validatePasswordConfirm } from '../../auth/passwordValidation';
import { patchUser } from '../api';
import type { UserPatchDto } from '../types';

export default function PasswordCard({
  userUri,
  open,
  onOpenChange,
}: {
  userUri: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const { t } = useTranslation();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [fieldErrors, setFieldErrors] = useState<
    Partial<Record<'password' | 'passwordConfirm' | 'currentPassword', string>>
  >({});
  const [done, setDone] = useState(false);
  const limits = useClientConfig().user;

  const mutation = useMutation({
    mutationFn: (patch: UserPatchDto) => patchUser(userUri, patch),
    onMutate: () => ({ email: useSessionStore.getState().currentUser?.email }),
    onSuccess: async (_updated, variables, context) => {
      setDone(true);
      onOpenChange(false);
      setCurrent('');
      setNext('');
      setConfirm('');
      setFieldErrors({});
      const email = context?.email;
      const newPassword = variables.password;
      if (email && newPassword) {
        try {
          await useSessionStore.getState().login(email, newPassword);
        } catch {
          // login() already logged out.
        }
      }
    },
    onError: (err) => {
      if (err instanceof ApiError && err.body?.errors?.length) {
        const nextErrors: typeof fieldErrors = {};
        for (const fe of err.body.errors) {
          if (
            fe.field === 'password'
            || fe.field === 'passwordConfirm'
            || fe.field === 'currentPassword'
          ) {
            nextErrors[fe.field] = fe.message;
          }
        }
        if (Object.keys(nextErrors).length > 0) {
          setFieldErrors((prev) => ({ ...prev, ...nextErrors }));
        }
      }
    },
  });

  function passwordMsg(code: ReturnType<typeof validatePassword>): string | null {
    if (code === 'tooShort') {
      return t('auth.register.passwordTooShort', { count: limits.registrationPasswordMinLength });
    }
    if (code === 'tooLong') {
      return t('auth.register.passwordTooLong', { count: limits.registrationPasswordMaxLength });
    }
    return null;
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setDone(false);
    const pwdErr = passwordMsg(validatePassword(next));
    const confirmErr = validatePasswordConfirm(next, confirm) ? t('profile.me.passwordMismatch') : null;
    const nextErrors: typeof fieldErrors = {};
    if (pwdErr) nextErrors.password = pwdErr;
    if (confirmErr) nextErrors.passwordConfirm = confirmErr;
    setFieldErrors(nextErrors);
    if (pwdErr) {
      document.getElementById('newPassword')?.focus();
      return;
    }
    if (confirmErr) {
      document.getElementById('newPasswordConfirm')?.focus();
      return;
    }
    mutation.mutate({ password: next, passwordConfirm: confirm, currentPassword: current });
  }

  return (
    <div className="profile-card profile-card--section">
      <h2 className="profile-section-title">{t('profile.me.passwordSectionTitle')}</h2>
      <hr className="profile-card__divider" />
      <p className="text-muted small mb-3">{t('profile.me.passwordSectionHint')}</p>

      {done && (
        <div className="alert alert-success" role="alert">
          {t('profile.me.passwordChanged')}
        </div>
      )}

      {!open ? (
        <Button variant="outline-primary" onClick={() => onOpenChange(true)}>
          {t('profile.me.changePassword')}
        </Button>
      ) : (
        <Form onSubmit={onSubmit} noValidate style={{ maxWidth: 520 }}>
          <p className="text-muted small">{t('profile.me.passwordIntro')}</p>
          <Form.Group className="mb-3" controlId="currentPassword">
            <Form.Label>{t('profile.me.currentPassword')}</Form.Label>
            <Form.Control
              type="password"
              value={current}
              autoComplete="current-password"
              isInvalid={!!fieldErrors.currentPassword}
              onChange={(e) => {
                setCurrent(e.target.value);
                setFieldErrors((prev) => {
                  if (!prev.currentPassword) return prev;
                  const cleared = { ...prev };
                  delete cleared.currentPassword;
                  return cleared;
                });
              }}
              required
            />
            {fieldErrors.currentPassword ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.currentPassword}</div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="newPassword">
            <Form.Label>{t('profile.me.newPassword')}</Form.Label>
            <Form.Control
              type="password"
              value={next}
              autoComplete="new-password"
              isInvalid={!!fieldErrors.password}
              onChange={(e) => {
                const value = e.target.value;
                setNext(value);
                const msg = passwordMsg(validatePassword(value));
                setFieldErrors((prev) => {
                  const errs = { ...prev };
                  if (msg) errs.password = msg;
                  else delete errs.password;
                  if (confirm) {
                    const mismatch = validatePasswordConfirm(value, confirm)
                      ? t('profile.me.passwordMismatch')
                      : null;
                    if (mismatch) errs.passwordConfirm = mismatch;
                    else delete errs.passwordConfirm;
                  }
                  return errs;
                });
              }}
              required
            />
            {fieldErrors.password ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.password}</div>
            ) : (
              <Form.Text className="text-muted">
                {t('auth.register.passwordHint', {
                  min: limits.registrationPasswordMinLength,
                  max: limits.registrationPasswordMaxLength,
                })}
              </Form.Text>
            )}
          </Form.Group>
          <Form.Group className="mb-3" controlId="newPasswordConfirm">
            <Form.Label>{t('profile.me.newPasswordConfirm')}</Form.Label>
            <Form.Control
              type="password"
              value={confirm}
              autoComplete="new-password"
              isInvalid={!!fieldErrors.passwordConfirm}
              onChange={(e) => {
                const value = e.target.value;
                setConfirm(value);
                const mismatch = validatePasswordConfirm(next, value)
                  ? t('profile.me.passwordMismatch')
                  : null;
                setFieldErrors((prev) => {
                  const errs = { ...prev };
                  if (mismatch) errs.passwordConfirm = mismatch;
                  else delete errs.passwordConfirm;
                  return errs;
                });
              }}
              required
            />
            {fieldErrors.passwordConfirm ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.passwordConfirm}</div>
            ) : null}
          </Form.Group>
          {mutation.isError && (
            <div className="alert alert-danger" role="alert">
              {apiErrorMessage(t, mutation.error)}
            </div>
          )}
          <div className="d-flex gap-2">
            <Button
              type="button"
              variant="outline-secondary"
              onClick={() => {
                onOpenChange(false);
                setFieldErrors({});
                setCurrent('');
                setNext('');
                setConfirm('');
              }}
            >
              {t('profile.common.cancel')}
            </Button>
            <Button type="submit" variant="primary" disabled={mutation.isPending}>
              {mutation.isPending ? t('profile.common.saving') : t('profile.me.changePassword')}
            </Button>
          </div>
        </Form>
      )}
    </div>
  );
}
