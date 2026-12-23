import { useState, type FormEvent } from 'react';
import { Alert, Button } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { ApiError } from '../../../api/client';
import { useClientConfig } from '../../../api/clientConfig';
import { FieldView } from '../../../components/ryden';
import { useApiErrorMessage } from '../hooks';
import {
  carValidationLimits,
  publishValidationI18nParams,
  validatePublishDescription,
  validatePublishMinimumRentalDays,
} from '../publishCarValidation';
import type { CarDto, CarPatchDto } from '../types';
import { useUrlMode } from '../useUrlMode';

interface CarAttributesCardProps {
  car: CarDto;
  busy: boolean;
  /** Rejects when the API does not take the change. */
  onSave: (patch: CarPatchDto) => Promise<void>;
}

/**
 * The description and minimum days of the car, or their form while the URL has `?edit=attributes`. A deactivated car
 * has no form.
 */
export default function CarAttributesCard({ car, busy, onSave }: CarAttributesCardProps) {
  const { t } = useTranslation();
  const mode = useUrlMode('edit');
  const editable = car.status !== 'deactivated';
  const editing = editable && mode.value === 'attributes';
  const [saved, setSaved] = useState(false);

  return (
    <article className="card ry-glass-flat rounded-4 mb-4">
      <div className="card-body p-4">
        <div className="d-flex align-items-center justify-content-between gap-2 mb-3">
          <h2 className="h5 fw-semibold mb-0">{t('owner.detail.dataSection')}</h2>
          {editable && !editing ? (
            <Button
              type="button"
              variant="outline-primary"
              size="sm"
              onClick={() => {
                setSaved(false);
                mode.open('attributes');
              }}
              disabled={busy}
            >
              <i className="bi bi-pencil me-1" aria-hidden="true" />
              {t('owner.detail.edit')}
            </Button>
          ) : null}
        </div>
        {saved && !editing ? (
          <div className="alert alert-success py-2 small" role="alert">
            {t('owner.detail.saved')}
          </div>
        ) : null}
        {editing ? (
          <CarAttributesForm
            car={car}
            busy={busy}
            onSave={onSave}
            onSaved={() => {
              setSaved(true);
              mode.close();
            }}
            onCancel={mode.close}
          />
        ) : (
          <div className="d-flex flex-column gap-3">
            <FieldView
              label={t('owner.detail.description')}
              value={car.description?.trim() ? car.description : t('owner.detail.notSpecified')}
              multiline
            />
            <FieldView
              label={t('owner.detail.minimumRentalDays')}
              value={String(car.minimumRentalDays || 1)}
            />
          </div>
        )}
      </div>
    </article>
  );
}

interface CarAttributesFormProps extends CarAttributesCardProps {
  onSaved: () => void;
  onCancel: () => void;
}

/** Starts from the car as it was when the form opened: reading the car again keeps what was typed. */
function CarAttributesForm({ car, busy, onSave, onSaved, onCancel }: CarAttributesFormProps) {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const clientConfig = useClientConfig();
  const { descriptionMaxLength } = carValidationLimits(clientConfig);
  const [description, setDescription] = useState(car.description ?? '');
  const [minDays, setMinDays] = useState(String(car.minimumRentalDays ?? 1));
  const [descriptionError, setDescriptionError] = useState<string | null>(null);
  const [minDaysError, setMinDaysError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  function validationText(key: string | null): string | null {
    return key ? t(key, publishValidationI18nParams()) : null;
  }

  function showErrors(nextDescriptionError: string | null, nextMinDaysError: string | null) {
    setDescriptionError(nextDescriptionError);
    setMinDaysError(nextMinDaysError);
    if (nextDescriptionError) document.getElementById('detailDescription')?.focus();
    else if (nextMinDaysError) document.getElementById('detailMinDays')?.focus();
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const invalidDescription = validationText(validatePublishDescription(description));
    const invalidMinDays = validationText(validatePublishMinimumRentalDays(minDays));
    showErrors(invalidDescription, invalidMinDays);
    if (invalidDescription || invalidMinDays) return;
    try {
      await onSave({ description: description.trim(), minimumRentalDays: Number(minDays) || 1 });
    } catch (err) {
      const errors = (err instanceof ApiError && err.body?.errors) || [];
      const messageOf = (field: string) => errors.find((fe) => fe.field === field)?.message ?? null;
      showErrors(messageOf('description'), messageOf('minimumRentalDays'));
      if (errors.length === 0 || errors.some((fe) => fe.field !== 'description' && fe.field !== 'minimumRentalDays')) {
        setError(errorMessage(err, 'owner.detail.errors.saveFailed'));
      }
      return;
    }
    onSaved();
  }

  return (
    <form onSubmit={(e) => { void onSubmit(e); }} noValidate>
      {error ? <Alert variant="danger" role="alert">{error}</Alert> : null}
      <div className="mb-3">
        <label className="form-label" htmlFor="detailDescription">{t('owner.detail.description')}</label>
        <textarea
          id="detailDescription"
          className={`form-control${descriptionError ? ' is-invalid' : ''}`}
          rows={3}
          maxLength={descriptionMaxLength}
          value={description}
          aria-invalid={descriptionError ? true : undefined}
          onChange={(e) => {
            setDescription(e.target.value);
            setDescriptionError(validationText(validatePublishDescription(e.target.value)));
          }}
        />
        {descriptionError ? (
          <div className="text-danger d-block small mt-1" role="alert">{descriptionError}</div>
        ) : null}
      </div>
      <div className="mb-3">
        <label className="form-label" htmlFor="detailMinDays">{t('owner.detail.minimumRentalDays')}</label>
        <input
          id="detailMinDays"
          type="number"
          min={1}
          max={clientConfig.maxBillableDays}
          className={`form-control${minDaysError ? ' is-invalid' : ''}`}
          style={{ maxWidth: '10rem' }}
          value={minDays}
          aria-invalid={minDaysError ? true : undefined}
          onChange={(e) => {
            setMinDays(e.target.value);
            setMinDaysError(validationText(validatePublishMinimumRentalDays(e.target.value)));
          }}
        />
        {minDaysError ? (
          <div className="text-danger d-block small mt-1" role="alert">{minDaysError}</div>
        ) : null}
      </div>
      <div className="d-flex justify-content-end gap-2">
        <Button type="button" variant="outline-secondary" onClick={onCancel} disabled={busy}>
          {t('owner.detail.cancel')}
        </Button>
        <Button type="submit" variant="primary" disabled={busy}>
          <i className="bi bi-check-lg me-1" aria-hidden="true" />
          {t('owner.detail.save')}
        </Button>
      </div>
    </form>
  );
}
