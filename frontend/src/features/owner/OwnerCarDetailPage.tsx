import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { sameResource } from '../../api/uri';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Alert, Button } from 'react-bootstrap';
import { ApiError } from '../../api/client';
import { megabytesToBytes, useClientConfig } from '../../api/clientConfig';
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
import { carName } from '../../i18n/carName';
import { hasCbu, useApiErrorMessage, useCarModel, useCarReservationPreview, useCurrentUserId } from './hooks';
import { ApiErrorView, LoadingBlock, ReceiptUploadPicker, AuthenticatedCoverMedia, ConfirmModal } from '../../components/ryden';
import ReservationListCard from '../reservations/components/ReservationListCard';
import { reservationListError } from '../reservations/reservationError';
import AvailabilityManager from './AvailabilityManager';
import CarAttributesCard from './components/CarAttributesCard';
import CarEarningsDashboard from './components/CarEarningsDashboard';
import CarNoticeCard from './components/CarNoticeCard';
import ChooseModelCard from './components/ChooseModelCard';
import GalleryManager from './GalleryManager';
import PublishedNotice from './publish/PublishedNotice';
import { STATUS_BADGE, TOGGLEABLE_STATUSES, type CarDto, type CarPatchDto, type PictureDto } from './types';
import { paths } from '../../routes/paths';
import { resolveResourceUri } from '../../api/resourceUri';
import { carDetailTo, ownerReservationsCarTo, type OwnerCarDetailLocationState } from '../../routes/navigationState';

export default function OwnerCarDetailPage() {
  const { t } = useTranslation();
  const maxDocumentMegabytes = useClientConfig().upload.maxProfileDocumentMegabytes;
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
  const [galleryChanges, setGalleryChanges] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loadFailure, setLoadFailure] = useState<ApiError | null>(null);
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

  const reservationsPreview = useCarReservationPreview(car?.links.reservations);
  const carModel = useCarModel(car?.links.model);

  useEffect(() => {
    if (!carSelfUri || !ownerId) return;
    if (currentUserRole == null) return;
    let active = true;
    setCar(null);
    setCoverMedia(null);
    setError(null);
    setLoadFailure(null);
    setModelSaved(false);
    fetchCar(carSelfUri)
      .then((res) => {
        if (!active) return;
        if (!sameResource(res.data.links.owner, currentUser?.links?.self) && currentUserRole !== 'admin') {
          setLoadFailure(new ApiError(403));
          return;
        }
        setCar(res.data);
      })
      .catch((err) => {
        if (!active) return;
        if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
          setLoadFailure(err);
          return;
        }
        setError(errorMessage(err, 'owner.detail.errors.loadFailed'));
      });
    return () => { active = false; };
  }, [carSelfUri, ownerId, currentUser?.links?.self, currentUserRole, navigate, errorMessage]);

  // Header cover: the first image or, in a gallery with only videos, its first item.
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
      .catch(() => { /* the header falls back to the placeholder icon */ });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [car?.links.self, ownerId, galleryChanges]);

  async function applyPatch(patch: CarPatchDto) {
    if (!car) return;
    setBusy(true);
    try {
      setCar((await patchCar(car.links.self, patch)).data);
    } finally {
      setBusy(false);
    }
  }

  async function changeStatus(status: 'active' | 'paused') {
    setError(null);
    try {
      await applyPatch({ status });
    } catch (err) {
      setError(errorMessage(err, 'owner.detail.errors.statusFailed'));
    }
  }

  // Pausing asks for a confirmation; resuming does not.
  function onTogglePauseClick() {
    if (!car) return;
    if (car.status === 'paused') {
      void changeStatus('active');
    } else {
      setShowPause(true);
    }
  }

  function confirmPause() {
    setShowPause(false);
    void changeStatus('paused');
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

  function onGalleryChanged() {
    setGalleryChanges((n) => n + 1);
    if (car?.status === 'lack_doc') refreshCar();
  }

  /** The server moves the status of the car by itself when what the car lacked is completed. */
  function refreshCar() {
    if (!car) return;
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

  if (loadFailure) {
    return <ApiErrorView error={loadFailure} backHref={paths.myCars} />;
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

  // Deactivating a car is final: from then on it is only shown.
  const deactivated = car.status === 'deactivated';
  const modelPending = carModel.data?.validated === false;
  const needsModel = !car.links.model && !deactivated;
  const noModelHint = [
    t('owner.detail.noModel.reason'),
    needsModel && t(currentUser?.blocked ? 'owner.detail.noModel.blocked' : 'owner.detail.noModel.choose'),
  ].filter(Boolean).join(' ');
  const isPaused = car.status === 'paused';
  // A blocked account shows over the status of the car, unless the car is deactivated or paused by an admin.
  const ownerBlocked = !!currentUser?.blocked && !deactivated && car.status !== 'admin_paused';
  // The owner cannot undo the pause of an admin.
  const canTogglePause = !ownerBlocked && TOGGLEABLE_STATUSES.includes(car.status);
  // The owner can do nothing on a car paused by an admin or deactivated.
  const canDeactivate = !deactivated && car.status !== 'admin_paused';
  const missingCbu = car.status === 'lack_doc' && !hasCbu(currentUser);
  const missingIdentity = car.status === 'lack_doc' && !currentUser?.identityUploaded;
  const missingPhoto = car.status === 'lack_doc' && !modelPending && !car.links.cover;
  const publicCarLink = id ? carDetailTo(id, car.links.self) : null;
  const reservationsLink = id ? ownerReservationsCarTo(id, car.links.self) : null;

  return (
    <div className="container pt-5 pb-4">
      <nav aria-label={t('breadcrumb.aria')} className="mb-3">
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
        {/* Main column */}
        <div className="col-lg-8">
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
                  <h1 className="h5 fw-semibold mb-2 ryden-text-break">
                    {carName(car, t)}
                    {car.year ? <span className="text-secondary fw-normal"> ({car.year})</span> : null}
                  </h1>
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

          {/* While the brand or the model waits for approval there is only a notice. */}
          {modelPending ? (
            <CarNoticeCard title={t('owner.detail.modelPending')} hint={t('owner.detail.modelPendingHint')} />
          ) : (
          <>
          {needsModel ? (
            <ChooseModelCard car={car} blocked={!!currentUser?.blocked} onChosen={onModelChosen} />
          ) : null}

          <CarAttributesCard car={car} busy={busy} onSave={applyPatch} />

          <GalleryManager car={car} onChanged={onGalleryChanged} />
          </>
          )}
        </div>

        {/* Sidebar: status, actions, insurance */}
        <div className="col-lg-4">
          <article className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 d-flex flex-column gap-3">
              <div>
                <span className="text-secondary small text-uppercase fw-semibold d-block mb-2" style={{ letterSpacing: '.04em' }}>
                  {t('owner.detail.statusLabel')}
                </span>
                {/* A blocked account shows over the status of the car. */}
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

              {deactivated && (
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

              {/* Insurance */}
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
                {!deactivated && <p className="small text-secondary mb-2">{t('owner.detail.insurance.hint')}</p>}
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
                    {!deactivated && (
                      <Button
                        type="button"
                        variant="outline-danger"
                        size="sm"
                        onClick={() => setShowRemoveInsurance(true)}
                        disabled={busy}
                      >
                        {t('owner.detail.insurance.removeDocument')}
                      </Button>
                    )}
                    {!deactivated && !showReplaceInsurance && (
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
                {!deactivated && (!car.hasInsurance || showReplaceInsurance) && (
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
                      maxBytes={megabytesToBytes(maxDocumentMegabytes)}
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
                        fileTooLarge: t('owner.detail.insurance.fileTooLarge', { maxMb: maxDocumentMegabytes }),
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
          {car.links.model ? null : <CarNoticeCard title={t('owner.availability.title')} hint={noModelHint} />}
          {car.links.model && !modelPending && !deactivated ? <AvailabilityManager car={car} blocked={!!currentUser?.blocked} onChanged={refreshCar} /> : null}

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
              ) : reservationsPreview.isLoadingError ? (
                <div className="alert alert-danger mb-0" role="alert">
                  {reservationListError(t, reservationsPreview.error)}
                </div>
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
          confirmPause();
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
