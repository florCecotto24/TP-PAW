import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button } from 'react-bootstrap';
import { ApiError } from '../../../api/client';
import { useClientConfig } from '../../../api/clientConfig';
import { BreadcrumbTrail, ConfirmModal, FileInputField } from '../../../components/ryden';
import { useUnsavedChangesGuard } from '../../../router/useUnsavedChangesGuard';
import { fetchCar, publishCar } from '../api';
import GalleryPicker from '../GalleryPicker';
import { useApiErrorMessage } from '../hooks';
import {
  carValidationLimits,
  currentCarYearMax,
  normalizePlate,
  PUBLISH_GALLERY_ERROR_KEYS,
  publishCarValidationErrors,
  normalizeYearDigits,
  publishValidationI18nParams,
  publishValidationMessage,
  validatePublishCarYear,
  validatePublishDescription,
  validatePublishMinimumRentalDays,
  validatePublishPlate,
} from '../publishCarValidation';
import type {
  CarCreateDto,
  CarDto,
  Powertrain,
  Transmission,
} from '../types';
import { CarTypeSelect, CatalogFields } from './CatalogFields';
import { useCatalogChoice } from './useCatalogChoice';

/** Field keys that map to under-input Spring-style errors (not the top alert). */
const FIELD_ERROR_KEYS = new Set([
  'owner.publish.errors.plateRequired',
  'owner.publish.errors.plateSize',
  'owner.publish.errors.yearInvalid',
  'owner.publish.errors.yearMin',
  'owner.publish.errors.yearMax',
  'owner.publish.errors.brandRequired',
  'owner.publish.errors.brandSize',
  'owner.publish.errors.modelRequired',
  'owner.publish.errors.modelSize',
  'owner.publish.errors.modelSelectRequired',
  'owner.publish.errors.descriptionSize',
  'owner.publish.errors.minimumRentalDaysInvalid',
]);

const TRANSMISSIONS: Transmission[] = ['manual', 'automatic', 'semi_automatic'];
const POWERTRAINS: Powertrain[] = ['gasoline', 'diesel', 'electric', 'hybrid', 'cng'];

const INITIAL_TRANSMISSION: Transmission = 'manual';
const INITIAL_POWERTRAIN: Powertrain = 'gasoline';
const INITIAL_MINIMUM_RENTAL_DAYS = '1';



// =============================================================================
// (2) Formulario de publicación.
// =============================================================================
export default function PublishCarForm({
  onPublished,
}: {
  onPublished: (car: CarDto, newCatalogEntry: boolean) => void;
}) {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const carValidation = carValidationLimits(useClientConfig());

  const catalog = useCatalogChoice(() => setError(errorMessage(null, 'owner.errors.catalogLoad')));

  // Atributos del auto.
  const [plate, setPlate] = useState('');
  const [year, setYear] = useState('');
  const [transmission, setTransmission] = useState<Transmission>(INITIAL_TRANSMISSION);
  const [powertrain, setPowertrain] = useState<Powertrain>(INITIAL_POWERTRAIN);
  const [description, setDescription] = useState('');
  const [minimumRentalDays, setMinimumRentalDays] = useState(INITIAL_MINIMUM_RENTAL_DAYS);
  const [pictures, setPictures] = useState<File[]>([]);
  const [picturesError, setPicturesError] = useState<string | null>(null);
  const [insuranceError, setInsuranceError] = useState<string | null>(null);
  const [insurance, setInsurance] = useState<File | null>(null);
  const insuranceInputRef = useRef<HTMLInputElement>(null);

  const [error, setError] = useState<string | null>(null);
  /** Under-field errors (paridad con {@code form:errors path="…"}). */
  const [plateError, setPlateError] = useState<string | null>(null);
  const [yearError, setYearError] = useState<string | null>(null);
  const [minDaysError, setMinDaysError] = useState<string | null>(null);
  const [descriptionError, setDescriptionError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  /** Categoría solo al crear un modelo nuevo ("Otro…"); si el modelo ya existe en catálogo, viene de la BD. */
  const showCategory = catalog.asksType;

  const dirty = catalog.dirty
    || [plate, year, description].some((v) => v !== '')
    || transmission !== INITIAL_TRANSMISSION
    || powertrain !== INITIAL_POWERTRAIN
    || minimumRentalDays !== INITIAL_MINIMUM_RENTAL_DAYS
    || pictures.length > 0
    || insurance != null;
  const guard = useUnsavedChangesGuard(dirty);
  const leaveText = submitting ? 'owner.publish.leaveSubmitting' : 'owner.publish.leave';

  const mountedRef = useRef(false);
  useEffect(() => {
    mountedRef.current = true;
    return () => { mountedRef.current = false; };
  }, []);

  const onPicturesChange = useCallback((files: File[]) => {
    setPictures(files);
    setPicturesError(null);
  }, []);

  function fieldErrorMessage(key: string | null): string | null {
    if (!key) return null;
    return t(key, publishValidationI18nParams());
  }

  function applyPlateValidation(raw: string): boolean {
    const key = validatePublishPlate(raw);
    setPlateError(fieldErrorMessage(key));
    return key == null;
  }

  function applyYearValidation(raw: string): boolean {
    const key = validatePublishCarYear(raw);
    setYearError(fieldErrorMessage(key));
    return key == null;
  }

  function applyMinDaysValidation(raw: string): boolean {
    const key = validatePublishMinimumRentalDays(raw);
    setMinDaysError(fieldErrorMessage(key));
    return key == null;
  }

  function applyDescriptionValidation(raw: string): boolean {
    const key = validatePublishDescription(raw);
    setDescriptionError(fieldErrorMessage(key));
    return key == null;
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);

    const invalidCatalogField = catalog.validate();
    const plateOk = applyPlateValidation(plate);
    const yearOk = applyYearValidation(year);
    const minDaysOk = applyMinDaysValidation(minimumRentalDays);
    const descriptionOk = applyDescriptionValidation(description);

    const mediaKeys = publishCarValidationErrors({
      brandSel: catalog.brandSel,
      modelSel: catalog.modelSel,
      newBrandName: catalog.newBrandName,
      newModelName: catalog.newModelName,
      plate,
      year,
      description,
      pictures,
      insurance,
    }).filter((key) => !FIELD_ERROR_KEYS.has(key));
    const picturesKey = mediaKeys.find((key) => PUBLISH_GALLERY_ERROR_KEYS.has(key));
    const insuranceKey = mediaKeys.find((key) => !PUBLISH_GALLERY_ERROR_KEYS.has(key));
    setPicturesError(picturesKey ? fieldErrorMessage(picturesKey) : null);
    setInsuranceError(insuranceKey ? fieldErrorMessage(insuranceKey) : null);

    if (invalidCatalogField) {
      document.getElementById(`publish${invalidCatalogField}`)?.focus();
      return;
    }
    if (!plateOk) {
      document.getElementById('publishPlate')?.focus();
      return;
    }
    if (!yearOk) {
      document.getElementById('publishYear')?.focus();
      return;
    }
    if (!minDaysOk) {
      document.getElementById('publishMinDays')?.focus();
      return;
    }
    if (!descriptionOk) {
      document.getElementById('publishDescription')?.focus();
      return;
    }

    if (picturesKey) {
      document.getElementById('publishPictures')?.focus();
      return;
    }
    if (insuranceKey) {
      document.getElementById('publishInsurance')?.focus();
      return;
    }

    setSubmitting(true);
    try {
      const { modelUri, newCatalogEntry } = await catalog.resolve();
      const normalizedPlate = normalizePlate(plate);
      const yearNum = year.trim() ? Number(year.trim()) : undefined;
      const body: CarCreateDto = {
        plate: normalizedPlate,
        year: yearNum,
        ...(showCategory ? { type: catalog.type } : {}),
        transmission,
        powertrain,
        description: description.trim() || undefined,
        minimumRentalDays: Number(minimumRentalDays),
        modelUri,
      };
      const res = await publishCar(body, pictures, insurance);
      // El POST devuelve el CarDto; si por algún motivo no viene cuerpo, lo releemos desde Location.
      let car = res.data;
      if (!car) {
        const loc = res.location;
        if (loc) car = (await fetchCar(loc)).data;
      }
      if (car && mountedRef.current) {
        onPublished(car, newCatalogEntry);
      }
    } catch (err) {
      if (err instanceof ApiError && err.body?.errors?.length) {
        // In the order of the screen: the focus goes to the first one with an error.
        const targets: Record<string, { show: (message: string) => void; id: string }> = {
          plate: { show: setPlateError, id: 'publishPlate' },
          year: { show: setYearError, id: 'publishYear' },
          minimumRentalDays: { show: setMinDaysError, id: 'publishMinDays' },
          description: { show: setDescriptionError, id: 'publishDescription' },
        };
        const { errors } = err.body;
        let allShownByField = true;
        for (const fe of errors) {
          const target = targets[fe.field];
          if (!target) {
            allShownByField = false;
            continue;
          }
          target.show(publishValidationMessage(t, fe.message)
            ?? (fe.message || t('owner.publish.errors.failed')));
        }
        const first = Object.keys(targets).find((field) => errors.some((fe) => fe.field === field));
        if (first) document.getElementById(targets[first].id)?.focus();
        if (allShownByField) return;
      }
      if (err instanceof Error && err.message.startsWith('owner.')) {
        setError(t(err.message));
      } else {
        setError(errorMessage(err, 'owner.publish.errors.failed'));
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="container py-5">
      <BreadcrumbTrail currentLabel={t('owner.publish.title')} />
      <div className="row justify-content-center">
        <div className="col-md-8 col-lg-6">
          <div className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 p-md-5">
              <h4 className="fw-semibold mb-2">{t('owner.publish.title')}</h4>
              <p className="text-secondary small mb-4">{t('owner.publish.prerequisitesNote')}</p>

              <form onSubmit={onSubmit} noValidate>
                {error && <Alert variant="danger" role="alert">{error}</Alert>}

                {/* ── Marca y modelo ──────────────────────────────── */}
                <h6 className="fw-semibold text-secondary text-uppercase mb-3" style={{ letterSpacing: '.04em' }}>
                  {t('owner.publish.catalogSection')}
                </h6>

                <CatalogFields choice={catalog} idPrefix="publish" />

                {/* ── Datos del auto ──────────────────────────────── */}
                <h6 className="fw-semibold text-secondary text-uppercase mb-3 mt-4" style={{ letterSpacing: '.04em' }}>
                  {t('owner.publish.carSection')}
                </h6>

                <div className="mb-3">
                  <label className="form-label required-label" htmlFor="publishPlate">{t('owner.publish.plate')}</label>
                  <input
                    id="publishPlate"
                    className={`form-control${plateError ? ' is-invalid' : ''}`}
                    style={{ textTransform: 'uppercase' }}
                    value={plate}
                    maxLength={carValidation.plateMaxLength}
                    aria-invalid={plateError ? true : undefined}
                    aria-describedby={plateError ? 'publishPlateError' : undefined}
                    onChange={(e) => {
                      const next = normalizePlate(e.target.value);
                      setPlate(next);
                      applyPlateValidation(next);
                    }}
                    onBlur={() => applyPlateValidation(plate)}
                    required
                  />
                  {plateError ? (
                    <div id="publishPlateError" className="text-danger d-block small mt-1" role="alert">
                      {plateError}
                    </div>
                  ) : null}
                </div>

                <div className="mb-3">
                  <label className="form-label" htmlFor="publishYear">{t('owner.publish.year')}</label>
                  <input
                    id="publishYear"
                    type="text"
                    inputMode="numeric"
                    className={`form-control${yearError ? ' is-invalid' : ''}`}
                    value={year}
                    maxLength={4}
                    placeholder={String(currentCarYearMax())}
                    aria-invalid={yearError ? true : undefined}
                    aria-describedby={yearError ? 'publishYearError' : undefined}
                    onChange={(e) => {
                      const next = normalizeYearDigits(e.target.value);
                      setYear(next);
                      applyYearValidation(next);
                    }}
                    onBlur={() => applyYearValidation(year)}
                  />
                  {yearError ? (
                    <div id="publishYearError" className="text-danger d-block small mt-1" role="alert">
                      {yearError}
                    </div>
                  ) : (
                    <small className="text-muted">
                      {t('owner.publish.yearHint', publishValidationI18nParams())}
                    </small>
                  )}
                </div>

                <div className="row g-3 mb-3">
                  {showCategory ? (
                    <div className="col-md-4">
                      <CarTypeSelect choice={catalog} id="publishType" />
                    </div>
                  ) : null}
                  <div className={showCategory ? 'col-md-4' : 'col-md-6'}>
                    <label className="form-label" htmlFor="publishTransmission">{t('owner.publish.transmission')}</label>
                    <select id="publishTransmission" className="form-select" value={transmission} onChange={(e) => setTransmission(e.target.value as Transmission)}>
                      {TRANSMISSIONS.map((v) => (
                        <option key={v} value={v}>{t(`owner.enums.transmission.${v}`)}</option>
                      ))}
                    </select>
                  </div>
                  <div className={showCategory ? 'col-md-4' : 'col-md-6'}>
                    <label className="form-label" htmlFor="publishPowertrain">{t('owner.publish.powertrain')}</label>
                    <select id="publishPowertrain" className="form-select" value={powertrain} onChange={(e) => setPowertrain(e.target.value as Powertrain)}>
                      {POWERTRAINS.map((v) => (
                        <option key={v} value={v}>{t(`owner.enums.powertrain.${v}`)}</option>
                      ))}
                    </select>
                  </div>
                </div>

                <div className="mb-3">
                  <label className="form-label required-label" htmlFor="publishMinDays">{t('owner.publish.minimumRentalDays')}</label>
                  <input
                    id="publishMinDays"
                    type="number"
                    min={1}
                    className={`form-control${minDaysError ? ' is-invalid' : ''}`}
                    style={{ maxWidth: '10rem' }}
                    value={minimumRentalDays}
                    aria-invalid={minDaysError ? true : undefined}
                    aria-describedby={minDaysError ? 'publishMinDaysError' : undefined}
                    onChange={(e) => {
                      const next = e.target.value;
                      setMinimumRentalDays(next);
                      applyMinDaysValidation(next);
                    }}
                    onBlur={() => applyMinDaysValidation(minimumRentalDays)}
                    required
                  />
                  {minDaysError ? (
                    <div id="publishMinDaysError" className="text-danger d-block small mt-1" role="alert">
                      {minDaysError}
                    </div>
                  ) : null}
                </div>

                <div className="mb-3">
                  <label className="form-label" htmlFor="publishDescription">{t('owner.publish.description')}</label>
                  <textarea
                    id="publishDescription"
                    className={`form-control${descriptionError ? ' is-invalid' : ''}`}
                    rows={3}
                    maxLength={carValidation.descriptionMaxLength}
                    value={description}
                    aria-invalid={descriptionError ? true : undefined}
                    aria-describedby={descriptionError ? 'publishDescriptionError' : undefined}
                    onChange={(e) => {
                      const next = e.target.value;
                      setDescription(next);
                      applyDescriptionValidation(next);
                    }}
                    onBlur={() => applyDescriptionValidation(description)}
                  />
                  {descriptionError ? (
                    <div id="publishDescriptionError" className="text-danger d-block small mt-1" role="alert">
                      {descriptionError}
                    </div>
                  ) : null}
                </div>

                {/* ── Fotos y seguro ──────────────────────────────── */}
                <h6 className="fw-semibold text-secondary text-uppercase mb-3 mt-4" style={{ letterSpacing: '.04em' }}>
                  {t('owner.publish.filesSection')}
                </h6>

                <GalleryPicker
                  onChange={onPicturesChange}
                  inputId="publishPictures"
                  submitError={picturesError}
                />

                <div className="mb-4">
                  <label className="form-label d-block" htmlFor="publishInsurance">{t('owner.publish.insurance')}</label>
                  <FileInputField
                    id="publishInsurance"
                    inputRef={insuranceInputRef}
                    accept="image/*,application/pdf"
                    fileNames={insurance ? [insurance.name] : []}
                    error={insuranceError}
                    onFiles={(files) => {
                      const file = files[0] ?? null;
                      setInsurance(file);
                      setInsuranceError(null);
                      if (file && file.size > carValidation.maxInsuranceBytes) {
                        setInsuranceError(t('owner.publish.errors.insuranceTooLarge', publishValidationI18nParams()));
                        if (insuranceInputRef.current) insuranceInputRef.current.value = '';
                        setInsurance(null);
                      }
                    }}
                  />
                  {insurance ? (
                    <button
                      type="button"
                      className="btn btn-sm btn-outline-danger mt-2"
                      onClick={() => {
                        setInsurance(null);
                        if (insuranceInputRef.current) insuranceInputRef.current.value = '';
                      }}
                    >
                      <i className="bi bi-trash me-1" aria-hidden="true" />
                      {t('owner.publish.removeInsurance')}
                    </button>
                  ) : null}
                </div>

                <div className="d-flex justify-content-end mt-2">
                  <Button type="submit" variant="primary" disabled={submitting}>
                    {submitting ? (
                      <>
                        <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true" />
                        {t('owner.publish.submitting')}
                      </>
                    ) : (
                      <>
                        <i className="bi bi-check-lg me-1" aria-hidden="true" />
                        {t('owner.publish.submit')}
                      </>
                    )}
                  </Button>
                </div>
              </form>
            </div>
          </div>
        </div>
      </div>
      <ConfirmModal
        id="publishLeaveModal"
        title={t(`${leaveText}.title`)}
        message={t(`${leaveText}.message`)}
        action="#"
        cancelLabel={t(`${leaveText}.stay`)}
        confirmLabel={t(`${leaveText}.confirm`)}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        open={guard.leaving}
        onOpenChange={(open) => { if (!open) guard.stay(); }}
        onSubmit={(e) => {
          e.preventDefault();
          guard.leave();
        }}
      />
    </div>
  );
}
