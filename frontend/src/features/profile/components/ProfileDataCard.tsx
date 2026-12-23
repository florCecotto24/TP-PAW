import { useEffect, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button, Form } from 'react-bootstrap';
import { useMutation } from '@tanstack/react-query';
import { FieldView, FlatpickrDateInput } from '../../../components/ryden';
import { useClientConfig } from '../../../api/clientConfig';
import { ApiError } from '../../../api/client';
import type { UserDto as SessionUserDto } from '../../../api/types';
import { useSessionStore } from '../../../session/sessionStore';
import { apiErrorMessage } from '../../../api/apiErrorMessage';
import { formatDate, wallTodayYmd } from '../../../i18n/dateFormat';
import { patchUser } from '../api';
import type { ProfileFormValues, UserDto, UserPatchDto } from '../types';
import {
  diffProfilePatch,
  sanitizePhone as sanitizeProfilePhone,
  validateBirthDate,
  validateCbu,
  validatePhone,
} from '../profileValidation';

function toForm(u: UserDto): ProfileFormValues {
  return {
    forename: u.forename ?? '',
    surname: u.surname ?? '',
    phoneNumber: u.phoneNumber ?? '',
    birthDate: u.birthDate ?? '',
    about: u.about ?? '',
    cbu: u.cbu ?? '',
  };
}

export default function ProfileDataCard({
  user,
  userUri,
  editing,
  onEditingChange,
  onSaved,
}: {
  user: UserDto;
  userUri: string;
  editing: boolean;
  onEditingChange: (editing: boolean) => void;
  onSaved: () => void;
}) {
  const { t, i18n } = useTranslation();
  const [form, setForm] = useState<ProfileFormValues>(() => toForm(user));
  const [done, setDone] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<
    Partial<Record<'forename' | 'surname' | 'phoneNumber' | 'birthDate' | 'cbu', string>>
  >({});
  const { user: userLimits, cbuRequiredDigits: cbuDigits } = useClientConfig();

  useEffect(() => setForm(toForm(user)), [user]);

  const mutation = useMutation({
    mutationFn: (patch: UserPatchDto) => patchUser(userUri, patch),
    onSuccess: (updated) => {
      useSessionStore.setState({ currentUser: updated as unknown as SessionUserDto });
      setDone(true);
      onEditingChange(false);
      onSaved();
    },
    onError: (err) => {
      if (err instanceof ApiError && err.body?.errors?.length) {
        const nextErrors: typeof fieldErrors = {};
        for (const fe of err.body.errors) {
          if (
            fe.field === 'forename' ||
            fe.field === 'surname' ||
            fe.field === 'phoneNumber' ||
            fe.field === 'birthDate' ||
            fe.field === 'cbu'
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

  function sanitizePhone(raw: string): string {
    return sanitizeProfilePhone(raw, userLimits.profilePhoneMaxLength);
  }

  function phoneError(raw: string): string | null {
    return validatePhone(raw, userLimits.profilePhoneMaxLength)
      ? t('profile.me.phoneInvalid', { max: userLimits.profilePhoneMaxLength })
      : null;
  }

  function birthDateError(raw: string): string | null {
    return validateBirthDate(raw, wallTodayYmd()) ? t('profile.me.birthDateFuture') : null;
  }

  function cbuError(raw: string): string | null {
    return validateCbu(raw, cbuDigits) ? t('profile.me.cbuInvalid', { digits: cbuDigits }) : null;
  }

  function update<K extends keyof ProfileFormValues>(key: K, value: string) {
    setForm((f) => ({ ...f, [key]: value }));
    setDone(false);
    if (key === 'forename' || key === 'surname') {
      setFieldErrors((prev) => {
        const next = { ...prev };
        delete next[key as 'forename' | 'surname'];
        return next;
      });
    } else if (key === 'phoneNumber') {
      const msg = phoneError(value);
      setFieldErrors((prev) => {
        const next = { ...prev };
        if (msg) next.phoneNumber = msg;
        else delete next.phoneNumber;
        return next;
      });
    } else if (key === 'birthDate') {
      const msg = birthDateError(value);
      setFieldErrors((prev) => {
        const next = { ...prev };
        if (msg) next.birthDate = msg;
        else delete next.birthDate;
        return next;
      });
    } else if (key === 'cbu') {
      const msg = cbuError(value);
      setFieldErrors((prev) => {
        const next = { ...prev };
        if (msg) next.cbu = msg;
        else delete next.cbu;
        return next;
      });
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    const nextErrors: typeof fieldErrors = {};
    const phoneMsg = phoneError(form.phoneNumber);
    const birthMsg = birthDateError(form.birthDate);
    const cbuMsg = cbuError(form.cbu);
    if (phoneMsg) nextErrors.phoneNumber = phoneMsg;
    if (birthMsg) nextErrors.birthDate = birthMsg;
    if (cbuMsg) nextErrors.cbu = cbuMsg;
    setFieldErrors(nextErrors);
    if (phoneMsg) {
      document.getElementById('phoneNumber')?.focus();
      return;
    }
    if (birthMsg) {
      document.getElementById('birthDate')?.focus();
      return;
    }
    if (cbuMsg) {
      document.getElementById('cbu')?.focus();
      return;
    }
    const patch = diffProfilePatch(user, form);
    if (Object.keys(patch).length === 0) {
      onEditingChange(false);
      return;
    }
    mutation.mutate(patch);
  }

  const orDash = (v?: string | null) => (v && v.trim() ? v : t('profile.common.notSpecified'));

  if (!editing) {
    return (
      <div className="profile-card profile-card--section">
        <div className="profile-card__section-header">
          <h2 className="profile-section-title">{t('profile.me.optionalSection')}</h2>
          <Button variant="outline-primary" size="sm" onClick={() => onEditingChange(true)}>
            {t('profile.common.edit')}
          </Button>
        </div>
        <hr className="profile-card__divider" />
        {done && (
          <div className="alert alert-success" role="alert">
            {t('profile.common.saved')}
          </div>
        )}
        <div className="profile-fields-grid">
          <FieldView label={t('profile.me.forename')} value={orDash(form.forename)} />
          <FieldView label={t('profile.me.surname')} value={orDash(form.surname)} />
          <FieldView label={t('profile.me.phoneNumber')} value={orDash(form.phoneNumber)} />
          <FieldView
            label={t('profile.me.birthDate')}
            value={form.birthDate ? formatDate(form.birthDate, i18n.language) : orDash('')}
          />
          <FieldView label={t('profile.me.cbu')} value={orDash(form.cbu)} />
          <FieldView label={t('profile.me.about')} value={orDash(form.about)} multiline />
        </div>
      </div>
    );
  }

  return (
    <div className="profile-card profile-card--section">
      <h2 className="profile-section-title">{t('profile.me.optionalSection')}</h2>
      <hr className="profile-card__divider" />
      <Form onSubmit={onSubmit} noValidate>
        {mutation.isError && (
          <div className="alert alert-danger" role="alert">
            {apiErrorMessage(t, mutation.error)}
          </div>
        )}
        <div className="profile-fields-grid">
          <Form.Group className="mb-3" controlId="forename">
            <Form.Label>{t('profile.me.forename')}</Form.Label>
            <Form.Control
              value={form.forename}
              autoComplete="given-name"
              maxLength={userLimits.displayNamePartMaxLength}
              onChange={(e) => update('forename', e.target.value)}
              required
              isInvalid={!!fieldErrors.forename}
            />
            {fieldErrors.forename ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.forename}</div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="surname">
            <Form.Label>{t('profile.me.surname')}</Form.Label>
            <Form.Control
              value={form.surname}
              autoComplete="family-name"
              maxLength={userLimits.displayNamePartMaxLength}
              onChange={(e) => update('surname', e.target.value)}
              required
              isInvalid={!!fieldErrors.surname}
            />
            {fieldErrors.surname ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.surname}</div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="phoneNumber">
            <Form.Label>{t('profile.me.phoneNumber')}</Form.Label>
            <Form.Control
              value={form.phoneNumber}
              autoComplete="tel"
              inputMode="tel"
              maxLength={userLimits.profilePhoneMaxLength}
              isInvalid={!!fieldErrors.phoneNumber}
              onChange={(e) => update('phoneNumber', sanitizePhone(e.target.value))}
            />
            {fieldErrors.phoneNumber ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.phoneNumber}</div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="birthDate">
            <Form.Label>{t('profile.me.birthDate')}</Form.Label>
            <FlatpickrDateInput
              id="birthDate"
              value={form.birthDate}
              maxDate="today"
              autoComplete="bday"
              allowClear
              clearLabel={t('profile.me.clearBirthDate')}
              isInvalid={!!fieldErrors.birthDate}
              aria-invalid={fieldErrors.birthDate ? true : undefined}
              aria-describedby={fieldErrors.birthDate ? 'birthDateError' : undefined}
              onChange={(ymd) => update('birthDate', ymd)}
            />
            {fieldErrors.birthDate ? (
              <div id="birthDateError" className="text-danger small d-block mt-1" role="alert">
                {fieldErrors.birthDate}
              </div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="cbu">
            <Form.Label>{t('profile.me.cbu')}</Form.Label>
            <Form.Control
              value={form.cbu}
              inputMode="numeric"
              maxLength={cbuDigits}
              isInvalid={!!fieldErrors.cbu}
              onChange={(e) => update('cbu', e.target.value)}
            />
            {fieldErrors.cbu ? (
              <div className="text-danger small d-block mt-1" role="alert">{fieldErrors.cbu}</div>
            ) : null}
          </Form.Group>
          <Form.Group className="mb-3" controlId="about">
            <Form.Label>{t('profile.me.about')}</Form.Label>
            <Form.Control
              as="textarea"
              rows={4}
              value={form.about}
              maxLength={userLimits.profileAboutMaxLength}
              onChange={(e) => update('about', e.target.value)}
            />
          </Form.Group>
        </div>
        <div className="profile-card__form-actions">
          <Button
            type="button"
            variant="outline-secondary"
            onClick={() => {
              setForm(toForm(user));
              setFieldErrors({});
              onEditingChange(false);
            }}
          >
            {t('profile.common.cancel')}
          </Button>
          <Button type="submit" variant="primary" disabled={mutation.isPending}>
            {mutation.isPending ? t('profile.common.saving') : t('profile.common.save')}
          </Button>
        </div>
      </Form>
    </div>
  );
}
