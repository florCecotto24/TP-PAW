import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button } from 'react-bootstrap';
import { ApiError } from '../../../api/client';
import { useClientConfig } from '../../../api/clientConfig';
import { BreadcrumbTrail, CatalogSelect, ConfirmModal, FileInputField } from '../../../components/ryden';
import { useUnsavedChangesGuard } from '../../../router/useUnsavedChangesGuard';
import {
  createBrand,
  createModel,
  fetchBrands,
  fetchCar,
  fetchModels,
  publishCar,
} from '../api';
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
  validatePublishNewBrandName,
  validatePublishNewModelName,
  validatePublishPlate,
} from '../publishCarValidation';
import type {
  BrandDto,
  CarCreateDto,
  CarDto,
  CarType,
  ModelDto,
  Powertrain,
  Transmission,
} from '../types';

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

const CAR_TYPES: CarType[] = [
  'sedan', 'hatchback', 'suv', 'coupe', 'convertible', 'wagon', 'van', 'pickup',
];
const TRANSMISSIONS: Transmission[] = ['manual', 'automatic', 'semi_automatic'];
const POWERTRAINS: Powertrain[] = ['gasoline', 'diesel', 'electric', 'hybrid', 'cng'];

const OTHER = '__other__';

const INITIAL_TYPE: CarType = 'sedan';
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

  // Catálogo.
  const [brands, setBrands] = useState<BrandDto[]>([]);
  const [models, setModels] = useState<ModelDto[]>([]);
  const [brandSel, setBrandSel] = useState<string>(''); // self URN o OTHER
  const [modelSel, setModelSel] = useState<string>(''); // self URN o OTHER
  const [newBrandName, setNewBrandName] = useState('');
  const [newModelName, setNewModelName] = useState('');

  // Atributos del auto.
  const [plate, setPlate] = useState('');
  const [year, setYear] = useState('');
  const [type, setType] = useState<CarType>(INITIAL_TYPE);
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
  const [newBrandError, setNewBrandError] = useState<string | null>(null);
  const [newModelError, setNewModelError] = useState<string | null>(null);
  const [brandSelectError, setBrandSelectError] = useState<string | null>(null);
  const [modelSelectError, setModelSelectError] = useState<string | null>(null);
  const [minDaysError, setMinDaysError] = useState<string | null>(null);
  const [descriptionError, setDescriptionError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  /** Categoría solo al crear un modelo nuevo ("Otro…"); si el modelo ya existe en catálogo, viene de la BD. */
  const showCategory = modelSel === OTHER;

  const dirty = [brandSel, modelSel, newBrandName, newModelName, plate, year, description].some((v) => v !== '')
    || type !== INITIAL_TYPE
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

  function applyNewBrandValidation(raw: string): boolean {
    const key = validatePublishNewBrandName(raw);
    setNewBrandError(fieldErrorMessage(key));
    return key == null;
  }

  function applyNewModelValidation(raw: string): boolean {
    const key = validatePublishNewModelName(raw);
    setNewModelError(fieldErrorMessage(key));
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

  function applyBrandSelectValidation(sel: string): boolean {
    if (!sel) {
      setBrandSelectError(fieldErrorMessage('owner.publish.errors.brandRequired'));
      return false;
    }
    setBrandSelectError(null);
    return true;
  }

  function applyModelSelectValidation(brand: string, model: string): boolean {
    if (!brand || brand === OTHER) {
      // New brand path: model must be "Otro" + name (validated separately).
      if (brand === OTHER && model !== OTHER) {
        setModelSelectError(fieldErrorMessage('owner.publish.errors.modelRequired'));
        return false;
      }
      setModelSelectError(null);
      return true;
    }
    if (!model) {
      setModelSelectError(fieldErrorMessage('owner.publish.errors.modelSelectRequired'));
      return false;
    }
    setModelSelectError(null);
    return true;
  }


  useEffect(() => {
    let active = true;
    fetchBrands()
      .then((res) => { if (active) setBrands(res.data ?? []); })
      .catch(() => { if (active) setError(errorMessage(null, 'owner.errors.catalogLoad')); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Al elegir marca existente, cargamos sus modelos (vía su link `models`).
  useEffect(() => {
    setModelSel('');
    setModels([]);
    setModelSelectError(null);
    setNewModelError(null);
    if (!brandSel || brandSel === OTHER) return;
    const brand = brands.find((b) => b.links.self === brandSel);
    if (!brand) return;
    let active = true;
    fetchModels(brand)
      .then((res) => { if (active) setModels(res.data ?? []); })
      .catch(() => { /* deja la lista vacía: el owner puede usar "Otro" */ });
    return () => { active = false; };
  }, [brandSel, brands]);

  /** Resuelve marca/modelo a las partes del CarCreateDto, creando catálogo si "Otro". */
  async function resolveCatalog(): Promise<{ dto: Partial<CarCreateDto>; newCatalogEntry: boolean }> {
    // Marca.
    let brand: BrandDto | undefined;
    let createdEntry = false;
    if (brandSel === OTHER) {
      const name = newBrandName.trim();
      if (!name) throw new Error('owner.publish.errors.brandRequired');
      brand = (await createBrand(name)).data;
      createdEntry = true;
    } else {
      brand = brands.find((b) => b.links.self === brandSel);
    }
    if (!brand) throw new Error('owner.publish.errors.brandRequired');

    // Modelo.
    if (modelSel === OTHER) {
      const name = newModelName.trim();
      if (!name) throw new Error('owner.publish.errors.modelRequired');
      const model = (await createModel(brand, name, type)).data;
      if (!model?.links?.self) throw new Error('owner.publish.errors.failed');
      return { dto: { modelUri: model.links.self }, newCatalogEntry: true };
    }
    if (modelSel) {
      const existing = models.find((m) => m.links.self === modelSel);
      if (existing?.links?.self) {
        return { dto: { modelUri: existing.links.self }, newCatalogEntry: createdEntry };
      }
      // modelSel quedó stale (p.ej. cambió la marca): no mandar brandName solo.
      throw new Error('owner.publish.errors.modelSelectRequired');
    }
    throw new Error('owner.publish.errors.modelSelectRequired');
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);

    const brandSelOk = applyBrandSelectValidation(brandSel);
    const modelSelOk = applyModelSelectValidation(brandSel, modelSel);
    const newBrandOk = brandSel === OTHER ? applyNewBrandValidation(newBrandName) : true;
    const newModelOk = modelSel === OTHER ? applyNewModelValidation(newModelName) : true;
    const plateOk = applyPlateValidation(plate);
    const yearOk = applyYearValidation(year);
    const minDaysOk = applyMinDaysValidation(minimumRentalDays);
    const descriptionOk = applyDescriptionValidation(description);

    const mediaKeys = publishCarValidationErrors({
      brandSel,
      modelSel,
      newBrandName,
      newModelName,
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

    if (!brandSelOk) {
      document.getElementById('publishBrand')?.focus();
      return;
    }
    if (brandSel === OTHER && !newBrandOk) {
      document.getElementById('publishNewBrand')?.focus();
      return;
    }
    if (!modelSelOk) {
      document.getElementById('publishModel')?.focus();
      return;
    }
    if (modelSel === OTHER && !newModelOk) {
      document.getElementById('publishNewModel')?.focus();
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
      const { dto: catalog, newCatalogEntry } = await resolveCatalog();
      const normalizedPlate = normalizePlate(plate);
      const yearNum = year.trim() ? Number(year.trim()) : undefined;
      const body: CarCreateDto = {
        plate: normalizedPlate,
        year: yearNum,
        ...(showCategory ? { type } : {}),
        transmission,
        powertrain,
        description: description.trim() || undefined,
        minimumRentalDays: Number(minimumRentalDays),
        ...catalog,
      };
      const res = await publishCar(body, pictures, insurance);
      // El POST devuelve el CarDto (con status + modelValidated): de ahí derivamos
      // si mostramos "pendiente" (modelo nuevo) o "confirmación". Si por algún
      // motivo no viene cuerpo, lo releemos desde Location.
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

                <div className="mb-3">
                  <label className="form-label required-label" htmlFor="publishBrand">{t('owner.publish.brand')}</label>
                  <CatalogSelect
                    id="publishBrand"
                    placeholder={t('owner.publish.selectPlaceholder')}
                    searchPlaceholder={t('owner.publish.search')}
                    pendingLabel={t('owner.publish.pending')}
                    value={brandSel}
                    onChange={(next) => {
                      setBrandSel(next);
                      setBrandSelectError(null);
                      setModelSelectError(null);
                      setNewBrandError(null);
                      applyBrandSelectValidation(next);
                    }}
                    options={[
                      ...brands.map((b) => ({ value: b.links.self, label: b.name, pending: !b.validated })),
                      { value: OTHER, label: t('owner.publish.other') },
                    ]}
                  />
                  {brandSelectError ? (
                    <div id="publishBrandError" className="text-danger d-block small mt-1" role="alert">
                      {brandSelectError}
                    </div>
                  ) : null}
                </div>

                {brandSel === OTHER && (
                  <div className="mb-3">
                    <label className="form-label required-label" htmlFor="publishNewBrand">{t('owner.publish.newBrandName')}</label>
                    <input
                      id="publishNewBrand"
                      className={`form-control${newBrandError ? ' is-invalid' : ''}`}
                      value={newBrandName}
                      maxLength={carValidation.brandMaxLength}
                      aria-invalid={newBrandError ? true : undefined}
                      aria-describedby={newBrandError ? 'publishNewBrandError' : undefined}
                      onChange={(e) => {
                        const next = e.target.value;
                        setNewBrandName(next);
                        applyNewBrandValidation(next);
                      }}
                      onBlur={() => applyNewBrandValidation(newBrandName)}
                      required
                    />
                    {newBrandError ? (
                      <div id="publishNewBrandError" className="text-danger d-block small mt-1" role="alert">
                        {newBrandError}
                      </div>
                    ) : null}
                  </div>
                )}

                <div className="mb-3">
                  <label className="form-label required-label" htmlFor="publishModel">{t('owner.publish.model')}</label>
                  <CatalogSelect
                    id="publishModel"
                    placeholder={t('owner.publish.selectPlaceholder')}
                    disabledPlaceholder={t('owner.publish.selectBrandFirst')}
                    searchPlaceholder={t('owner.publish.search')}
                    pendingLabel={t('owner.publish.pending')}
                    value={modelSel}
                    onChange={(next) => {
                      setModelSel(next);
                      setNewModelError(null);
                      applyModelSelectValidation(brandSel, next);
                    }}
                    disabled={!brandSel}
                    options={[
                      ...models.map((m) => ({ value: m.links.self, label: m.name, pending: !m.validated })),
                      { value: OTHER, label: t('owner.publish.other') },
                    ]}
                  />
                  {modelSelectError ? (
                    <div id="publishModelError" className="text-danger d-block small mt-1" role="alert">
                      {modelSelectError}
                    </div>
                  ) : null}
                </div>

                {modelSel === OTHER && (
                  <div className="mb-3">
                    <label className="form-label required-label" htmlFor="publishNewModel">{t('owner.publish.newModelName')}</label>
                    <input
                      id="publishNewModel"
                      className={`form-control${newModelError ? ' is-invalid' : ''}`}
                      value={newModelName}
                      maxLength={carValidation.modelMaxLength}
                      aria-invalid={newModelError ? true : undefined}
                      aria-describedby={newModelError ? 'publishNewModelError' : undefined}
                      onChange={(e) => {
                        const next = e.target.value;
                        setNewModelName(next);
                        applyNewModelValidation(next);
                      }}
                      onBlur={() => applyNewModelValidation(newModelName)}
                      required
                    />
                    {newModelError ? (
                      <div id="publishNewModelError" className="text-danger d-block small mt-1" role="alert">
                        {newModelError}
                      </div>
                    ) : null}
                  </div>
                )}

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
                      <label className="form-label required-label" htmlFor="publishType">{t('owner.publish.type')}</label>
                      <select id="publishType" className="form-select" value={type} onChange={(e) => setType(e.target.value as CarType)}>
                        {CAR_TYPES.map((v) => (
                          <option key={v} value={v}>{t(`owner.enums.type.${v}`)}</option>
                        ))}
                      </select>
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
