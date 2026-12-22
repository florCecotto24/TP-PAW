import { useEffect, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { sameResource } from '../../api/uri';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Alert, Button } from 'react-bootstrap';
import { ApiError } from '../../api/client';
import { useClientConfig } from '../../api/clientConfig';
import { useSessionStore } from '../../session/sessionStore';
import {
  deactivateCar,
  deleteInsurance,
  fetchCar,
  fetchPictures,
  openInsurance,
  patchCar,
  uploadInsurance,
} from './api';
import { carName } from './carName';
import { hasCbu, useApiErrorMessage, useCarModel, useCarReservationPreview, useCurrentUserId } from './hooks';
import { LoadingBlock, FieldView, ReceiptUploadPicker, AuthenticatedCoverMedia, ConfirmModal } from '../../components/ryden';
import {
  validatePublishDescription,
  validatePublishMinimumRentalDays,
  publishValidationI18nParams,
  carValidationLimits,
} from './publishCarValidation';
import ReservationListCard from '../reservations/components/ReservationListCard';
import AvailabilityManager from './AvailabilityManager';
import CarEarningsDashboard from './components/CarEarningsDashboard';
import ChooseModelCard from './components/ChooseModelCard';
import GalleryManager from './GalleryManager';
import PublishedNotice from './publish/PublishedNotice';
import { STATUS_BADGE, TOGGLEABLE_STATUSES, type CarDto, type PictureDto } from './types';
import { paths } from '../../routes/paths';
import { resolveResourceUri } from '../../api/resourceUri';
import { carDetailTo, ownerReservationsCarTo, type OwnerCarDetailLocationState } from '../../routes/navigationState';

export default function OwnerCarDetailPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { id } = useParams<{ id: string }>();
  const carSelfFromNav = (location.state as OwnerCarDetailLocationState | null)?.carSelf;
  const carSelfUri = resolveResourceUri({
    stateUri: carSelfFromNav,
    querySelf: searchParams.get('self'),
    routeId: id,
    collection: 'cars',
  });
  const errorMessage = useApiErrorMessage();
  const currentUser = useSessionStore((s) => s.currentUser);
  const currentUserRole = currentUser?.role;
  const ownerId = useCurrentUserId();

  const [car, setCar] = useState<CarDto | null>(null);
  const [coverMedia, setCoverMedia] = useState<PictureDto | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [showDeactivate, setShowDeactivate] = useState(false);
  const [showPause, setShowPause] = useState(false);
  const [showRemoveInsurance, setShowRemoveInsurance] = useState(false);
  const [showReplaceInsurance, setShowReplaceInsurance] = useState(false);
  const [modelSaved, setModelSaved] = useState(false);
  const [insuranceSuccess, setInsuranceSuccess] = useState(false);
  const [insuranceRemoved, setInsuranceRemoved] = useState(false);
  const [insuranceViewError, setInsuranceViewError] = useState(false);
  const [insuranceViewBusy, setInsuranceViewBusy] = useState(false);

  const reservationsPreview = useCarReservationPreview(carSelfUri);
  const carModel = useCarModel(car?.links.model);

  // Edición de atributos (mismo patrón que perfil: vista → Editar → Cancelar/Guardar).
  const [editingAttributes, setEditingAttributes] = useState(false);
  const [attributesSaved, setAttributesSaved] = useState(false);
  const [description, setDescription] = useState('');
  const [minDays, setMinDays] = useState('1');
  const [descriptionError, setDescriptionError] = useState<string | null>(null);
  const [minDaysError, setMinDaysError] = useState<string | null>(null);
  const carValidation = carValidationLimits(useClientConfig());

  useEffect(() => {
    if (!carSelfUri || !ownerId) return;
    // Wait for UserDto before ACL (N-40): ownerId comes from URN sync, but role arrives async.
    if (currentUserRole == null) return;
    let active = true;
    setCar(null);
    setCoverMedia(null);
    setError(null);
    setEditingAttributes(false);
    setAttributesSaved(false);
    setModelSaved(false);
    fetchCar(carSelfUri)
      .then((res) => {
        if (!active) return;
        if (!sameResource(res.data.links.owner, currentUser?.links?.self) && currentUserRole !== 'admin') {
          navigate(paths.myCars, { replace: true });
          return;
        }
        setCar(res.data);
        setDescription(res.data.description ?? '');
        setMinDays(String(res.data.minimumRentalDays ?? 1));
      })
      .catch((err) => {
        if (!active) return;
        if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
          navigate(paths.myCars, { replace: true });
          return;
        }
        setError(errorMessage(err, 'owner.detail.errors.loadFailed'));
      });
    return () => { active = false; };
  }, [carSelfUri, ownerId, currentUser?.links?.self, currentUserRole, navigate, errorMessage]);

  // Portada de cabecera: prefer image, else first gallery item (legacy video-only cars).
  useEffect(() => {
    if (!car) {
      setCoverMedia(null);
      return;
    }
    let active = true;
    fetchPictures(car)
      .then((res) => {
        if (!active) return;
        const pictures = res.data ?? [];
        setCoverMedia(pictures.find((p) => p.kind === 'image') ?? pictures[0] ?? null);
      })
      .catch(() => { /* la cabecera cae al ícono placeholder si falla */ });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [car?.links.self, ownerId]);

  function syncAttributesFromCar(next: CarDto) {
    setDescription(next.description ?? '');
    setMinDays(String(next.minimumRentalDays ?? 1));
  }

  function beginEditAttributes() {
    if (!car) return;
    syncAttributesFromCar(car);
    setAttributesSaved(false);
    setDescriptionError(null);
    setMinDaysError(null);
    setEditingAttributes(true);
  }

  function cancelEditAttributes() {
    if (car) syncAttributesFromCar(car);
    setDescriptionError(null);
    setMinDaysError(null);
    setEditingAttributes(false);
  }

  async function applyPatch(
    patch: Parameters<typeof patchCar>[1],
    failKey?: string,
    shownInForm?: (err: unknown) => boolean,
  ) {
    const self = car?.links.self ?? carSelfUri;
    if (!self) return;
    setError(null);
    setBusy(true);
    try {
      const res = await patchCar(self, patch);
      setCar(res.data);
      syncAttributesFromCar(res.data);
      return res.data;
    } catch (err) {
      if (!shownInForm?.(err)) setError(errorMessage(err, failKey));
      return null;
    } finally {
      setBusy(false);
    }
  }

  // Reanudar (paused -> active) es directo; pausar (active -> paused) pide
  // confirmación, igual que el viejo myCarDetail (pauseListingModal).
  function onTogglePauseClick() {
    if (!car) return;
    if (car.status === 'paused') {
      void applyPatch({ status: 'active' }, 'owner.detail.errors.statusFailed');
    } else {
      setShowPause(true);
    }
  }

  function confirmPause() {
    setShowPause(false);
    void applyPatch({ status: 'paused' }, 'owner.detail.errors.statusFailed');
  }

  function showAttributeErrors(err: unknown): boolean {
    const errors = (err instanceof ApiError && err.body?.errors) || [];
    const descriptionMessage = errors.find((fe) => fe.field === 'description')?.message;
    const minDaysMessage = errors.find((fe) => fe.field === 'minimumRentalDays')?.message;
    if (descriptionMessage) setDescriptionError(descriptionMessage);
    if (minDaysMessage) setMinDaysError(minDaysMessage);
    if (descriptionMessage) document.getElementById('detailDescription')?.focus();
    else if (minDaysMessage) document.getElementById('detailMinDays')?.focus();
    return errors.length > 0
      && errors.every((fe) => fe.field === 'description' || fe.field === 'minimumRentalDays');
  }

  async function onSaveAttributes(e: FormEvent) {
    e.preventDefault();
    const descKey = validatePublishDescription(description);
    const daysKey = validatePublishMinimumRentalDays(minDays);
    setDescriptionError(descKey ? t(descKey, publishValidationI18nParams()) : null);
    setMinDaysError(daysKey ? t(daysKey, publishValidationI18nParams()) : null);
    if (descKey) {
      document.getElementById('detailDescription')?.focus();
      return;
    }
    if (daysKey) {
      document.getElementById('detailMinDays')?.focus();
      return;
    }
    const saved = await applyPatch(
      { description: description.trim(), minimumRentalDays: Number(minDays) || 1 },
      'owner.detail.errors.saveFailed',
      showAttributeErrors,
    );
    if (saved) {
      setEditingAttributes(false);
      setAttributesSaved(true);
    }
  }

  async function onDeactivate() {
    const self = car?.links.self ?? carSelfUri;
    if (!self || !car) return;
    setShowDeactivate(false);
    setBusy(true);
    setError(null);
    try {
      await deactivateCar(self);
      navigate(paths.myCars);
    } catch (err) {
      setError(errorMessage(err, 'owner.detail.errors.deactivateFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function onInsuranceConfirm(file: File) {
    if (!car) return;
    const self = car.links.self ?? carSelfUri;
    setBusy(true);
    setError(null);
    setInsuranceSuccess(false);
    setInsuranceRemoved(false);
    try {
      await uploadInsurance(car, file);
      if (!self) return;
      const refreshed = await fetchCar(self);
      setCar(refreshed.data);
      setInsuranceSuccess(true);
      setShowReplaceInsurance(false);
    } catch (err) {
      setError(errorMessage(err, 'owner.detail.errors.insuranceFailed'));
      throw err;
    } finally {
      setBusy(false);
    }
  }

  function onModelChosen(updated: CarDto) {
    setCar(updated);
    setModelSaved(true);
  }

  function onPhotoAdded() {
    if (car?.status !== 'lack_doc') return;
    fetchCar(car.links.self)
      .then((res) => setCar(res.data))
      .catch((err) => setError(errorMessage(err, 'owner.detail.errors.loadFailed')));
  }

  async function onDeleteInsurance() {
    if (!car) return;
    const self = car.links.self ?? carSelfUri;
    setShowRemoveInsurance(false);
    setBusy(true);
    setError(null);
    setInsuranceSuccess(false);
    setInsuranceRemoved(false);
    try {
      await deleteInsurance(car);
      if (!self) return;
      const refreshed = await fetchCar(self);
      setCar(refreshed.data);
      setInsuranceRemoved(true);
      setShowReplaceInsurance(false);
    } catch (err) {
      setError(errorMessage(err, 'owner.detail.errors.insuranceDeleteFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function onViewInsurance() {
    if (!car) return;
    setInsuranceViewError(false);
    setInsuranceViewBusy(true);
    try {
      const ok = await openInsurance(car);
      setInsuranceViewError(!ok);
    } finally {
      setInsuranceViewBusy(false);
    }
  }

  if (error && !car) {
    return (
      <div className="container pt-5 pb-4">
        <section className="reservation-management-header mb-4">
          <h1 className="h3 fw-bold mb-2">{t('owner.detail.title')}</h1>
        </section>
        <div className="alert alert-danger" role="alert">{error}</div>
      </div>
    );
  }

  if (!car || carModel.isLoading) {
    return (
      <div className="container pt-5 pb-4">
        <section className="reservation-management-header mb-4">
          <h1 className="h3 fw-bold mb-2">{t('owner.detail.title')}</h1>
        </section>
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }

  const modelPending = carModel.data?.validated === false;
  const needsModel = !car.links.model && car.status !== 'deactivated';
  const isPaused = car.status === 'paused';
  // El bloqueo de cuenta (comprobante de devolución
  // vencido) pisa el estado ACTIVE/PAUSED/LACK_DOC en el sidebar, salvo que el
  // auto ya esté desactivado o pausado por un admin (esos estados mandan).
  const ownerBlocked = !!currentUser?.blocked && car.status !== 'deactivated' && car.status !== 'admin_paused';
  // Solo el owner puede pausar/despausar; admin_paused no es revertible por el owner.
  const canTogglePause = !ownerBlocked && TOGGLEABLE_STATUSES.includes(car.status);
  // admin_paused y deactivated no tienen ninguna acción disponible para el owner
  // (el admin_paused solo se revierte por soporte); antes se mostraba "Desactivar"
  // también en admin_paused, que no corresponde.
  const canDeactivate = car.status !== 'deactivated' && car.status !== 'admin_paused';
  const missingCbu = car.status === 'lack_doc' && !hasCbu(currentUser);
  const missingIdentity = car.status === 'lack_doc' && !currentUser?.identityUploaded;
  const missingPhoto = car.status === 'lack_doc' && !modelPending && !car.links.cover;
  const publicCarLink = id ? carDetailTo(id, car.links.self) : null;
  const reservationsLink = id ? ownerReservationsCarTo(id, car.links.self) : null;

  return (
    <div className="container pt-5 pb-4">
      <nav aria-label="breadcrumb" className="mb-3">
        <ol className="breadcrumb mb-0">
          <li className="breadcrumb-item">
            <Link to={paths.myCars}>{t('owner.myCars.title')}</Link>
          </li>
          <li className="breadcrumb-item active" aria-current="page">
            {carName(car, t)}
          </li>
        </ol>
      </nav>

      {error && <Alert variant="danger" role="alert">{error}</Alert>}
      {modelSaved && <Alert variant="success" role="status">{t('owner.detail.noModel.saved')}</Alert>}

      <PublishedNotice car={car} modelPending={modelPending} />

      <div className="row g-4 align-items-start">
        {/* Columna principal */}
        <div className="col-lg-8">
          {/* Cabecera del auto */}
          <article className="card ry-glass-flat rounded-4 mb-4">
            <div className="card-body p-4">
              <div className="d-flex flex-column flex-md-row gap-3 align-items-start">
                <div className="reservation-detail-car-media rounded-3 overflow-hidden border flex-shrink-0">
                  {coverMedia ? (
                    <AuthenticatedCoverMedia
                      src={coverMedia.links.self}
                      size="thumb"
                      preferVideo={coverMedia.kind === 'video'}
                      alt={carName(car, t)}
                      className="w-100 h-100 bg-dark"
                      style={{ objectFit: 'cover' }}
                      fallback={
                        <div className="w-100 h-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary">
                          <i className="bi bi-car-front fs-1" aria-hidden="true" />
                        </div>
                      }
                    />
                  ) : (
                    <div className="w-100 h-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary">
                      <i className="bi bi-car-front fs-1" aria-hidden="true" />
                    </div>
                  )}
                </div>
                <div className="flex-grow-1 min-w-0">
                  <h2 className="h5 fw-semibold mb-2 ryden-text-break">
                    {carName(car, t)}
                    {car.year ? <span className="text-secondary fw-normal"> ({car.year})</span> : null}
                  </h2>
                  <div className="d-flex flex-wrap gap-2 mb-3">
                    {car.type ? (
                      <span className="badge text-bg-light border">{t(`owner.enums.type.${car.type}`)}</span>
                    ) : null}
                    <span className="badge text-bg-light border">{t(`owner.enums.transmission.${car.transmission}`)}</span>
                    <span className="badge text-bg-light border">{t(`owner.enums.powertrain.${car.powertrain}`)}</span>
                  </div>
                  <div className="d-flex align-items-center gap-2">
                    <span className="small text-secondary">{t('owner.publish.plate')}:</span>
                    <span className="small fw-medium">{car.plate}</span>
                  </div>
                  {modelPending && (
                    <p className="small text-info-emphasis mt-3 mb-0">
                      <i className="bi bi-clock-history me-1" aria-hidden="true" />
                      {t('owner.detail.modelPending')}
                    </p>
                  )}
                </div>
              </div>
            </div>
          </article>

          {/* Mientras la marca/modelo está pendiente de aprobación, el viejo
              ocultaba edición / galería / disponibilidad y mostraba solo un aviso. */}
          {modelPending ? (
            <article className="card ry-glass-flat rounded-4 mb-4">
              <div className="card-body p-4 d-flex flex-column align-items-center text-center gap-3">
                <i className="bi bi-clock-history fs-2 text-info-emphasis" aria-hidden="true" />
                <div>
                  <p className="fw-semibold mb-1">{t('owner.detail.modelPending')}</p>
                  <p className="small text-secondary mb-0">{t('owner.detail.modelPendingHint')}</p>
                </div>
              </div>
            </article>
          ) : (
          <>
          {needsModel ? (
            <ChooseModelCard car={car} blocked={!!currentUser?.blocked} onChosen={onModelChosen} />
          ) : null}

          {/* Datos del auto: vista → Editar → Cancelar/Guardar (como perfil). */}
          <article className="card ry-glass-flat rounded-4 mb-4">
            <div className="card-body p-4">
              <div className="d-flex align-items-center justify-content-between gap-2 mb-3">
                <h2 className="h5 fw-semibold mb-0">{t('owner.detail.dataSection')}</h2>
                {!editingAttributes ? (
                  <Button
                    type="button"
                    variant="outline-primary"
                    size="sm"
                    onClick={beginEditAttributes}
                    disabled={busy}
                  >
                    <i className="bi bi-pencil me-1" aria-hidden="true" />
                    {t('owner.detail.edit')}
                  </Button>
                ) : null}
              </div>
              {attributesSaved && !editingAttributes ? (
                <div className="alert alert-success py-2 small" role="alert">
                  {t('owner.detail.saved')}
                </div>
              ) : null}
              {!editingAttributes ? (
                <div className="d-flex flex-column gap-3">
                  <FieldView
                    label={t('owner.detail.description')}
                    value={
                      description.trim()
                        ? description
                        : t('owner.detail.notSpecified')
                    }
                    multiline
                  />
                  <FieldView
                    label={t('owner.detail.minimumRentalDays')}
                    value={String(Number(minDays) || 1)}
                  />
                </div>
              ) : (
                <form onSubmit={(e) => { void onSaveAttributes(e); }} noValidate>
                  <div className="mb-3">
                    <label className="form-label" htmlFor="detailDescription">{t('owner.detail.description')}</label>
                    <textarea
                      id="detailDescription"
                      className={`form-control${descriptionError ? ' is-invalid' : ''}`}
                      rows={3}
                      maxLength={carValidation.descriptionMaxLength}
                      value={description}
                      aria-invalid={descriptionError ? true : undefined}
                      onChange={(e) => {
                        const next = e.target.value;
                        setDescription(next);
                        const key = validatePublishDescription(next);
                        setDescriptionError(key ? t(key, publishValidationI18nParams()) : null);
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
                      className={`form-control${minDaysError ? ' is-invalid' : ''}`}
                      style={{ maxWidth: '10rem' }}
                      value={minDays}
                      aria-invalid={minDaysError ? true : undefined}
                      onChange={(e) => {
                        const next = e.target.value;
                        setMinDays(next);
                        const key = validatePublishMinimumRentalDays(next);
                        setMinDaysError(key ? t(key, publishValidationI18nParams()) : null);
                      }}
                    />
                    {minDaysError ? (
                      <div className="text-danger d-block small mt-1" role="alert">{minDaysError}</div>
                    ) : null}
                  </div>
                  <div className="d-flex justify-content-end gap-2">
                    <Button
                      type="button"
                      variant="outline-secondary"
                      onClick={cancelEditAttributes}
                      disabled={busy}
                    >
                      {t('owner.detail.cancel')}
                    </Button>
                    <Button type="submit" variant="primary" disabled={busy}>
                      <i className="bi bi-check-lg me-1" aria-hidden="true" />
                      {t('owner.detail.save')}
                    </Button>
                  </div>
                </form>
              )}
            </div>
          </article>

          <GalleryManager car={car} onPhotoAdded={onPhotoAdded} />
          </>
          )}
        </div>

        {/* Barra lateral: estado, acciones, seguro */}
        <div className="col-lg-4">
          <article className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 d-flex flex-column gap-3">
              <div>
                <span className="text-secondary small text-uppercase fw-semibold d-block mb-2" style={{ letterSpacing: '.04em' }}>
                  {t('owner.detail.statusLabel')}
                </span>
                {/* El bloqueo de cuenta pisa el badge de estado normal, igual que
                    (owner.blocked overrides ACTIVE/PAUSED/LACK_DOC). */}
                {ownerBlocked ? (
                  <span className="badge text-bg-danger w-100 py-2" style={{ whiteSpace: 'normal' }}>
                    {t('owner.detail.ownerBlockedBadge')}
                  </span>
                ) : (
                  <span className={`badge w-100 py-2 ${STATUS_BADGE[car.status]}`} style={{ whiteSpace: 'normal' }}>
                    {t(`owner.enums.status.${car.status}`)}
                  </span>
                )}
              </div>

              {publicCarLink ? (
                <Link
                  to={publicCarLink.pathname}
                  state={publicCarLink.state}
                  className="btn btn-outline-secondary w-100"
                >
                  <i className="bi bi-eye me-2" aria-hidden="true" />
                  {t('owner.detail.viewCar')}
                </Link>
              ) : null}

              {canTogglePause && (
                <Button
                  variant={isPaused ? 'success' : 'warning'}
                  className="w-100"
                  onClick={onTogglePauseClick}
                  disabled={busy}
                >
                  <i className={`bi ${isPaused ? 'bi-play-fill' : 'bi-pause-fill'} me-2`} aria-hidden="true" />
                  {isPaused ? t('owner.detail.unpause') : t('owner.detail.pause')}
                </Button>
              )}

              {reservationsLink ? (
                <Link
                  to={reservationsLink.pathname}
                  state={reservationsLink.state}
                  className="btn btn-outline-primary w-100"
                >
                  <i className="bi bi-calendar-check me-2" aria-hidden="true" />
                  {t('owner.detail.viewReservations')}
                </Link>
              ) : null}

              {ownerBlocked && (
                <p className="text-secondary small mb-0">{t('owner.detail.ownerBlockedHint')}</p>
              )}

              {missingCbu && (
                <div>
                  <p className="text-secondary small mb-2">{t('owner.detail.missingCbuHint')}</p>
                  <Link to={paths.profile} className="btn btn-primary w-100">
                    <i className="bi bi-person-fill me-2" aria-hidden="true" />
                    {t('owner.detail.missingCbuCta')}
                  </Link>
                </div>
              )}

              {missingIdentity && (
                <div>
                  <p className="text-secondary small mb-2">{t('owner.detail.missingIdentityHint')}</p>
                  <Link to={paths.profile} className="btn btn-primary w-100">
                    <i className="bi bi-person-fill me-2" aria-hidden="true" />
                    {t('owner.detail.missingIdentityCta')}
                  </Link>
                </div>
              )}

              {missingPhoto && (
                <p className="text-secondary small mb-0">{t('owner.detail.missingPhotoHint')}</p>
              )}

              {car.status === 'unavailable' && !ownerBlocked && (
                <p className="text-secondary small mb-0">{t('owner.detail.unavailableHint')}</p>
              )}

              {car.status === 'admin_paused' && (
                <p className="text-secondary small mb-0">{t('owner.detail.adminPausedHint')}</p>
              )}

              {car.status === 'deactivated' && (
                <p className="text-secondary small mb-0">{t('owner.detail.finishedHint')}</p>
              )}

              {canDeactivate && (
                <Button
                  variant="outline-danger"
                  className="w-100"
                  onClick={() => setShowDeactivate(true)}
                  disabled={busy}
                >
                  <i className="bi bi-x-circle me-2" aria-hidden="true" />
                  {t('owner.detail.deactivate')}
                </Button>
              )}

              {/* Seguro */}
              <div className="border rounded-3 p-3 bg-light">
                <div className="d-flex align-items-center gap-2 mb-2">
                  {car.hasInsurance ? (
                    <>
                      <i className="bi bi-shield-check text-success fs-5" aria-hidden="true" />
                      <span className="fw-semibold">{t('owner.detail.insurance.uploaded')}</span>
                    </>
                  ) : (
                    <>
                      <i className="bi bi-shield-exclamation ry-text-warning fs-5" aria-hidden="true" />
                      <span className="fw-semibold">{t('owner.detail.insurance.missing')}</span>
                    </>
                  )}
                </div>
                <p className="small text-secondary mb-2">{t('owner.detail.insurance.hint')}</p>
                {car.hasInsurance ? (
                  <div className="d-flex flex-wrap gap-2 mb-2">
                    <Button
                      type="button"
                      variant="outline-primary"
                      size="sm"
                      onClick={() => void onViewInsurance()}
                      disabled={insuranceViewBusy || busy}
                    >
                      {t('owner.detail.insurance.viewDocument')}
                    </Button>
                    <Button
                      type="button"
                      variant="outline-danger"
                      size="sm"
                      onClick={() => setShowRemoveInsurance(true)}
                      disabled={busy}
                    >
                      {t('owner.detail.insurance.removeDocument')}
                    </Button>
                    {!showReplaceInsurance && (
                      <Button
                        type="button"
                        variant="outline-primary"
                        size="sm"
                        onClick={() => setShowReplaceInsurance(true)}
                        disabled={busy}
                      >
                        {t('owner.detail.insurance.replace')}
                      </Button>
                    )}
                  </div>
                ) : null}
                {(!car.hasInsurance || showReplaceInsurance) && (
                  <div>
                    <label className="form-label small mb-1" htmlFor="detailInsurance">
                      {car.hasInsurance
                        ? t('owner.detail.insurance.replace')
                        : t('owner.detail.insurance.upload')}
                    </label>
                    <ReceiptUploadPicker
                      id="detailInsurance"
                      disabled={busy}
                      busy={busy}
                      onConfirm={onInsuranceConfirm}
                      labels={{
                        chooseFile: t('owner.detail.insurance.chooseFile'),
                        confirmUpload: t('owner.detail.insurance.confirmUpload'),
                        confirming: t('owner.detail.insurance.confirming'),
                        uploadAria: car.hasInsurance
                          ? t('owner.detail.insurance.replace')
                          : t('owner.detail.insurance.upload'),
                        replaceFile: t('owner.detail.insurance.replaceFile'),
                        removeFile: t('owner.detail.insurance.removeFile'),
                        invalidFile: t('owner.detail.insurance.invalidFile'),
                        fileTooLarge: t('owner.detail.insurance.fileTooLarge', { maxMb: 5 }),
                        uploadError: t('owner.detail.errors.insuranceFailed'),
                      }}
                    />
                    {car.hasInsurance && showReplaceInsurance && (
                      <Button
                        type="button"
                        variant="outline-secondary"
                        size="sm"
                        className="mt-2"
                        onClick={() => setShowReplaceInsurance(false)}
                        disabled={busy}
                      >
                        {t('owner.detail.cancel')}
                      </Button>
                    )}
                  </div>
                )}
                {insuranceSuccess ? (
                  <div className="alert alert-success mt-2 mb-0 py-2 small" role="alert">
                    {t('owner.detail.insurance.uploadSuccess')}
                  </div>
                ) : null}
                {insuranceRemoved ? (
                  <div className="alert alert-success mt-2 mb-0 py-2 small" role="alert">
                    {t('owner.detail.insurance.removeSuccess')}
                  </div>
                ) : null}
                {insuranceViewError ? (
                  <div className="alert alert-warning mt-2 mb-0 py-2 small" role="alert">
                    {t('owner.detail.insurance.viewError')}
                  </div>
                ) : null}
              </div>
            </div>
          </article>
        </div>

        <div className="col-lg-8">
          {!modelPending && <AvailabilityManager car={car} />}

          <CarEarningsDashboard earningsLink={car.links.earnings} />

          <article className="card ry-glass-flat rounded-4">
            <div className="card-body p-4">
              <div className="d-flex align-items-center justify-content-between mb-3 flex-wrap gap-2">
                <h2 className="h5 fw-semibold mb-0">{t('owner.detail.upcomingReservations.title')}</h2>
                {(reservationsPreview.data?.total ?? 0) > 0 && reservationsLink ? (
                  <Link
                    to={reservationsLink.pathname}
                    state={reservationsLink.state}
                    className="btn btn-outline-primary btn-sm"
                  >
                    {t('owner.detail.upcomingReservations.seeAll')}
                  </Link>
                ) : null}
              </div>
              {reservationsPreview.isLoading ? (
                <LoadingBlock variant="inline" />
              ) : reservationsPreview.data?.preview.length ? (
                <div className="d-flex flex-column gap-3">
                  {reservationsPreview.data.preview.map((reservation) => (
                    <ReservationListCard
                      key={reservation.links.self}
                      reservation={reservation}
                      role="owner"
                    />
                  ))}
                </div>
              ) : (
                <p className="text-secondary small mb-0">{t('owner.detail.upcomingReservations.empty')}</p>
              )}
            </div>
          </article>
        </div>
      </div>

      <ConfirmModal
        id="ownerCarDeactivateModal"
        title={t('owner.detail.deactivate')}
        message={t('owner.detail.confirmDeactivate')}
        action="#"
        cancelLabel={t('owner.detail.cancel')}
        confirmLabel={t('owner.detail.deactivate')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        busy={busy}
        open={showDeactivate}
        onOpenChange={(open) => {
          if (!open) setShowDeactivate(false);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          void onDeactivate();
        }}
      />

      <ConfirmModal
        id="ownerCarPauseModal"
        title={t('owner.detail.pause')}
        message={t('owner.detail.confirmPause')}
        action="#"
        cancelLabel={t('owner.detail.cancel')}
        confirmLabel={t('owner.detail.pause')}
        variant="warning"
        confirmButtonClass="btn btn-warning"
        focusCancel
        busy={busy}
        open={showPause}
        onOpenChange={(open) => {
          if (!open) setShowPause(false);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          void confirmPause();
        }}
      />

      <ConfirmModal
        id="ownerCarRemoveInsuranceModal"
        title={t('owner.detail.insurance.removeDocument')}
        message={t('owner.detail.insurance.removeConfirm')}
        action="#"
        cancelLabel={t('owner.detail.cancel')}
        confirmLabel={t('owner.detail.insurance.removeDocument')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        busy={busy}
        open={showRemoveInsurance}
        onOpenChange={(open) => {
          if (!open) setShowRemoveInsurance(false);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          void onDeleteInsurance();
        }}
      />
    </div>
  );
}
