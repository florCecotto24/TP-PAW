import { useState, type FormEvent } from 'react';
import { Alert, Button } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { patchCar } from '../api';
import { useApiErrorMessage } from '../hooks';
import { CarTypeSelect, CatalogFields } from '../publish/CatalogFields';
import { useCatalogChoice } from '../publish/useCatalogChoice';
import type { CarDto } from '../types';

interface ChooseModelCardProps {
  car: CarDto;
  /** A blocked owner cannot choose a model. */
  blocked: boolean;
  onChosen: (car: CarDto) => void;
}

/** What happened to a car whose brand or model was rejected, and the form that gives it another one. */
export default function ChooseModelCard({ car, blocked, onChosen }: ChooseModelCardProps) {
  const { t } = useTranslation();
  return (
    <article className="card ry-glass-flat rounded-4 mb-4">
      <div className="card-body p-4">
        <h2 className="h5 fw-semibold mb-3">{t('owner.detail.noModel.title')}</h2>
        <p className="mb-3">
          {t('owner.detail.noModel.reason')}{' '}
          {t(blocked ? 'owner.detail.noModel.blocked' : 'owner.detail.noModel.choose')}
        </p>
        {blocked ? null : <ChooseModelForm car={car} onChosen={onChosen} />}
      </div>
    </article>
  );
}

function ChooseModelForm({ car, onChosen }: Pick<ChooseModelCardProps, 'car' | 'onChosen'>) {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const catalog = useCatalogChoice(() => setError(t('owner.errors.catalogLoad')));

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const invalidField = catalog.validate();
    if (invalidField) {
      document.getElementById(`detail${invalidField}`)?.focus();
      return;
    }
    setSaving(true);
    try {
      const { modelUri } = await catalog.resolve();
      onChosen((await patchCar(car.links.self, { modelUri })).data);
    } catch (err) {
      setError(err instanceof Error && err.message.startsWith('owner.')
        ? t(err.message)
        : errorMessage(err, 'owner.detail.errors.modelFailed'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form onSubmit={(e) => { void onSubmit(e); }} noValidate>
      {error && <Alert variant="danger" role="alert">{error}</Alert>}
      <CatalogFields choice={catalog} idPrefix="detail" />
      {catalog.asksType ? (
        <div className="mb-3">
          <CarTypeSelect choice={catalog} id="detailType" />
        </div>
      ) : null}
      <div className="d-flex justify-content-end">
        <Button type="submit" variant="primary" disabled={saving}>
          <i className="bi bi-check-lg me-1" aria-hidden="true" />
          {t('owner.detail.noModel.submit')}
        </Button>
      </div>
    </form>
  );
}
