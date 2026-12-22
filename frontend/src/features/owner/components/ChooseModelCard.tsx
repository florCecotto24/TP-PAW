import { useRef, useState, type FormEvent } from 'react';
import { Alert, Button } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { createBrand, createModel, patchCar } from '../api';
import { useApiErrorMessage } from '../hooks';
import { CarTypeSelect, CatalogFields } from '../publish/CatalogFields';
import { useCatalogChoice } from '../publish/useCatalogChoice';
import type { BrandDto, CarDto, ModelDto } from '../types';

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

  // Entries already created: saving again after a later failure must not create them twice (409).
  const createdBrand = useRef<{ name: string; brand: BrandDto } | null>(null);
  const createdModel = useRef<{ key: string; model: ModelDto } | null>(null);

  async function resolveBrand(): Promise<BrandDto> {
    if (catalog.brand) return catalog.brand;
    const name = catalog.newBrandName.trim();
    if (createdBrand.current?.name !== name) {
      createdBrand.current = { name, brand: (await createBrand(name)).data };
    }
    return createdBrand.current.brand;
  }

  /** The chosen model, creating in the catalog the brand and the model typed under "Otro". */
  async function resolveModel(): Promise<ModelDto> {
    if (catalog.model) return catalog.model;
    const brand = await resolveBrand();
    const name = catalog.newModelName.trim();
    const key = JSON.stringify([brand.links.self, name, catalog.type]);
    if (createdModel.current?.key !== key) {
      createdModel.current = { key, model: (await createModel(brand, name, catalog.type)).data };
    }
    return createdModel.current.model;
  }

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
      const model = await resolveModel();
      onChosen((await patchCar(car.links.self, { modelUri: model.links.self })).data);
    } catch (err) {
      setError(errorMessage(err, 'owner.detail.errors.modelFailed'));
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
