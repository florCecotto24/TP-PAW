import { useTranslation } from 'react-i18next';
import { useClientConfig } from '../../../api/clientConfig';
import { CatalogSelect } from '../../../components/ryden';
import { carValidationLimits } from '../publishCarValidation';
import type { CarType } from '../types';
import { OTHER, type CatalogChoice } from './useCatalogChoice';

const CAR_TYPES: CarType[] = [
  'sedan', 'hatchback', 'suv', 'coupe', 'convertible', 'wagon', 'van', 'pickup',
];

function FieldError({ id, message }: { id: string; message: string | null }) {
  if (!message) return null;
  return <div id={id} className="text-danger d-block small mt-1" role="alert">{message}</div>;
}

/** Brand and model of a car, from the catalog or new ("Otro"). The ids of its fields start with `idPrefix`. */
export function CatalogFields({ choice, idPrefix }: { choice: CatalogChoice; idPrefix: string }) {
  const { t } = useTranslation();
  const limits = carValidationLimits(useClientConfig());
  const other = { value: OTHER, label: t('owner.publish.other') };

  return (
    <>
      <div className="mb-3">
        <label className="form-label required-label" htmlFor={`${idPrefix}Brand`}>{t('owner.publish.brand')}</label>
        <CatalogSelect
          id={`${idPrefix}Brand`}
          placeholder={t('owner.publish.selectPlaceholder')}
          searchPlaceholder={t('owner.publish.search')}
          pendingLabel={t('owner.publish.pending')}
          value={choice.brandSel}
          onChange={choice.chooseBrand}
          options={[
            ...choice.brands.map((b) => ({ value: b.links.self, label: b.name, pending: !b.validated })),
            other,
          ]}
        />
        <FieldError id={`${idPrefix}BrandError`} message={choice.brandSelectError} />
      </div>

      {choice.brandSel === OTHER && (
        <div className="mb-3">
          <label className="form-label required-label" htmlFor={`${idPrefix}NewBrand`}>{t('owner.publish.newBrandName')}</label>
          <input
            id={`${idPrefix}NewBrand`}
            className={`form-control${choice.newBrandError ? ' is-invalid' : ''}`}
            value={choice.newBrandName}
            maxLength={limits.brandMaxLength}
            aria-invalid={choice.newBrandError ? true : undefined}
            aria-describedby={choice.newBrandError ? `${idPrefix}NewBrandError` : undefined}
            onChange={(e) => choice.typeNewBrand(e.target.value)}
            onBlur={() => choice.checkNewBrand(choice.newBrandName)}
            required
          />
          <FieldError id={`${idPrefix}NewBrandError`} message={choice.newBrandError} />
        </div>
      )}

      <div className="mb-3">
        <label className="form-label required-label" htmlFor={`${idPrefix}Model`}>{t('owner.publish.model')}</label>
        <CatalogSelect
          id={`${idPrefix}Model`}
          placeholder={t('owner.publish.selectPlaceholder')}
          disabledPlaceholder={t('owner.publish.selectBrandFirst')}
          searchPlaceholder={t('owner.publish.search')}
          pendingLabel={t('owner.publish.pending')}
          value={choice.modelSel}
          onChange={choice.chooseModel}
          disabled={!choice.brandSel}
          options={[
            ...choice.models.map((m) => ({ value: m.links.self, label: m.name, pending: !m.validated })),
            other,
          ]}
        />
        <FieldError id={`${idPrefix}ModelError`} message={choice.modelSelectError} />
      </div>

      {choice.modelSel === OTHER && (
        <div className="mb-3">
          <label className="form-label required-label" htmlFor={`${idPrefix}NewModel`}>{t('owner.publish.newModelName')}</label>
          <input
            id={`${idPrefix}NewModel`}
            className={`form-control${choice.newModelError ? ' is-invalid' : ''}`}
            value={choice.newModelName}
            maxLength={limits.modelMaxLength}
            aria-invalid={choice.newModelError ? true : undefined}
            aria-describedby={choice.newModelError ? `${idPrefix}NewModelError` : undefined}
            onChange={(e) => choice.typeNewModel(e.target.value)}
            onBlur={() => choice.checkNewModel(choice.newModelName)}
            required
          />
          <FieldError id={`${idPrefix}NewModelError`} message={choice.newModelError} />
        </div>
      )}
    </>
  );
}

/** Body type of a new model. */
export function CarTypeSelect({ choice, id }: { choice: CatalogChoice; id: string }) {
  const { t } = useTranslation();
  return (
    <>
      <label className="form-label required-label" htmlFor={id}>{t('owner.publish.type')}</label>
      <select
        id={id}
        className="form-select"
        value={choice.type}
        onChange={(e) => choice.setType(e.target.value as CarType)}
      >
        {CAR_TYPES.map((v) => (
          <option key={v} value={v}>{t(`owner.enums.type.${v}`)}</option>
        ))}
      </select>
    </>
  );
}
