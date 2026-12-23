import { useMemo, useState } from 'react';
import { Trans, useTranslation } from 'react-i18next';
import { sameResource } from '../../../api/uri';
import { carName as carNameOf } from '../../../i18n/carName';
import { Link, useNavigate, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import BreadcrumbTrail from '../../../components/ryden/layout/BreadcrumbTrail';
import { ApiErrorView, LoadingBlock } from '../../../components/ryden';
import DocumentPromptModal from '../../../components/ryden/primitives/DocumentPromptModal';
import {
  createReservation,
  getCarSummary,
  getUser,
  idFromUri,
  uploadUserDocument,
} from '../api';
import { useCarBookableSegments } from '../../browse/hooks';
import { quoteReservation, toBookableSegments } from '../../browse/detailReservationFormLogic';
import { formatPrice } from '../format';
import { formatWallDateTime } from '../../../i18n/dateFormat';
import { reservationActionError } from '../reservationError';
import { useCurrentUser } from '../useCurrentUser';
import { useSessionStore } from '../../../session/sessionStore';
import { apiErrorMessage } from '../../../api/apiErrorMessage';
import { megabytesToBytes, useClientConfig } from '../../../api/clientConfig';
import { paths } from '../../../routes/paths';
import { resolveResourceUri } from '../../../api/resourceUri';
import {
  carDetailTo,
  reservationConfirmationTo,
  type NewReservationLocationState,
} from '../../../routes/navigationState';

export default function NewReservationPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { carId } = useParams<{ carId: string }>();
  const location = useLocation();
  const carSelfFromNav = (location.state as NewReservationLocationState | null)?.carSelf;
  const [searchParams] = useSearchParams();
  const { uri: myUri, isAuthenticated } = useCurrentUser();
  const maxDocumentMegabytes = useClientConfig().upload.maxProfileDocumentMegabytes;
  const userUri = useSessionStore((s) => s.currentUserUri);

  const carUri = resolveResourceUri({
    stateUri: carSelfFromNav,
    querySelf: searchParams.get('self'),
    routeId: carId,
    collection: 'cars',
  });

  const carQuery = useQuery({
    queryKey: ['reservations', 'new', 'car', carUri],
    queryFn: () => getCarSummary(carUri as string).then((r) => r.data),
    enabled: !!carUri,
  });

  // The same bookable segments the car page prices with: the total never comes from the URL.
  const segmentsQuery = useCarBookableSegments(carQuery.data?.links?.['bookable-segments']);

  const userQuery = useQuery({
    queryKey: ['reservations', 'new', 'user', userUri],
    queryFn: () => getUser(userUri as string).then((r) => r.data),
    enabled: !!userUri,
  });

  const fromDateTimeParam =
    searchParams.get('fromDateTime') ?? searchParams.get('from') ?? '';
  const untilDateTimeParam =
    searchParams.get('untilDateTime') ?? searchParams.get('until') ?? '';

  const startDate = fromDateTimeParam.slice(0, 10);
  const endDate = untilDateTimeParam.slice(0, 10);

  const [submitting, setSubmitting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [docsModalOpen, setDocsModalOpen] = useState(false);
  const [docsSaving, setDocsSaving] = useState(false);
  const [docsError, setDocsError] = useState<string | null>(null);
  const [pendingLicenseFile, setPendingLicenseFile] = useState<File | null>(null);
  const [pendingIdentityFile, setPendingIdentityFile] = useState<File | null>(null);

  const startIso = fromDateTimeParam.includes('T') ? fromDateTimeParam : startDate;
  const endIso = untilDateTimeParam.includes('T') ? untilDateTimeParam : endDate;

  const quote = useMemo(
    () => quoteReservation(startIso, endIso, toBookableSegments(segmentsQuery.data)),
    [startIso, endIso, segmentsQuery.data],
  );
  const availabilityUri = quote.availabilityUri;
  const estimatedTotal = quote.total;

  const licenseUploaded = userQuery.data?.licenseUploaded === true;
  const identityUploaded = userQuery.data?.identityUploaded === true;
  const docsOk = licenseUploaded && identityUploaded;

  const isOwnCar = sameResource(carQuery.data?.links.owner, myUri);

  const carName = carQuery.data ? carNameOf(carQuery.data, t) : '';

  const submitReservation = async () => {
    if (submitting) return;
    if (!carUri || !availabilityUri || !startIso || !endIso) {
      setActionError(t('res.new.missingParams'));
      return;
    }
    setSubmitting(true);
    setActionError(null);
    try {
      const res = await createReservation({
        carUri,
        availabilityUri,
        startDate: startIso,
        endDate: endIso,
      });
      await queryClient.invalidateQueries({ queryKey: ['reservations'] });
      const reservationSelf = res.data?.links.self ?? res.location ?? null;
      const reservationId = idFromUri(reservationSelf ?? '');
      if (reservationId) {
        const target = reservationConfirmationTo(reservationId, reservationSelf);
        navigate(target.pathname, { state: target.state });
      } else {
        navigate(paths.myReservations);
      }
    } catch (err) {
      setActionError(reservationActionError(t, err, 'new'));
    } finally {
      setSubmitting(false);
    }
  };

  const onSubmit = () => {
    setActionError(null);
    if (!docsOk) {
      setDocsError(null);
      setDocsModalOpen(true);
      return;
    }
    void submitReservation();
  };

  const onSaveDocs = async () => {
    const user = userQuery.data;
    if (!user || docsSaving) return;
    const needLicense = !licenseUploaded;
    const needIdentity = !identityUploaded;
    if ((needLicense && !pendingLicenseFile) || (needIdentity && !pendingIdentityFile)) {
      if (needLicense && needIdentity) setDocsError(t('res.new.docs.needBoth'));
      else if (needLicense) setDocsError(t('res.new.docs.needLicense'));
      else setDocsError(t('res.new.docs.needIdentity'));
      return;
    }
    const chosen = [needLicense ? pendingLicenseFile : null, needIdentity ? pendingIdentityFile : null];
    if (chosen.some((file) => file && file.size > megabytesToBytes(maxDocumentMegabytes))) {
      setDocsError(t('res.new.docs.fileTooLarge', { maxMb: maxDocumentMegabytes }));
      return;
    }
    setDocsSaving(true);
    setDocsError(null);
    try {
      if (needLicense && pendingLicenseFile) {
        await uploadUserDocument(user, 'license', pendingLicenseFile);
      }
      if (needIdentity && pendingIdentityFile) {
        await uploadUserDocument(user, 'identity', pendingIdentityFile);
      }
      await queryClient.invalidateQueries({ queryKey: ['reservations', 'new', 'user', userUri] });
      setDocsModalOpen(false);
      setPendingLicenseFile(null);
      setPendingIdentityFile(null);
      await submitReservation();
    } catch (err) {
      setDocsError(apiErrorMessage(t, err, 'res.new.docs.saveFailed'));
    } finally {
      setDocsSaving(false);
    }
  };

  if (!isAuthenticated) {
    return (
      <div className="container py-4">
        <div className="alert alert-warning">{t('res.list.needLogin')}</div>
        <Link to={paths.login} state={{ from: location.pathname + location.search }} className="btn btn-primary">
          {t('res.list.login')}
        </Link>
      </div>
    );
  }

  if (!carId) {
    return (
      <div className="container py-4">
        <div className="alert alert-warning">{t('res.new.missingParams')}</div>
        <Link to={paths.search} className="btn btn-link">{t('res.new.backToSearch')}</Link>
      </div>
    );
  }

  const loadError = carQuery.error ?? segmentsQuery.error ?? userQuery.error;
  if (loadError) {
    return (
      <ApiErrorView
        error={loadError}
        onRetry={() => {
          void carQuery.refetch();
          void segmentsQuery.refetch();
          void userQuery.refetch();
        }}
        backHref={paths.search}
        backLabel={t('browse.detail.backToSearch')}
      />
    );
  }

  const loading = carQuery.isLoading || segmentsQuery.isLoading || userQuery.isLoading;
  const carSelf = carSelfFromNav ?? carQuery.data?.links?.self;
  const carDetailLink = carId ? carDetailTo(carId, carSelf) : null;

  return (
    <div className="container py-5">
      <BreadcrumbTrail
        midLabel={carName}
        midHref={carDetailLink ?? undefined}
        currentLabel={t('res.new.title')}
      />
      <div className="row justify-content-center">
        <div className="col-md-8 col-lg-6">
          <div className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 p-md-5">
              {loading ? <LoadingBlock variant="page" className="py-3" /> : null}

              {!loading && (
                <>
                  <h1 className="h4 fw-bold mb-2">{t('res.new.heading')}</h1>
                  <p>
                    <Trans i18nKey="res.new.description" values={{ car: carName }} components={{ strong: <strong /> }} />
                  </p>

                  <p className="text-secondary small mt-3 mb-1">{t('res.new.paymentProofNotice')}</p>

                  {actionError ? (
                    <div className="alert alert-danger mt-3" role="alert">{actionError}</div>
                  ) : null}

                  {!startDate || !endDate ? (
                    <>
                      <div className="alert alert-warning mt-3 mb-0">{t('res.new.missingParams')}</div>
                      <Link to={paths.search} className="btn btn-link">{t('res.new.backToSearch')}</Link>
                    </>
                  ) : !availabilityUri || estimatedTotal == null ? (
                    <div className="alert alert-warning mt-3 mb-0">{t('browse.detail.noAvailability')}</div>
                  ) : (
                    <>
                      <div className="border rounded-3 p-3 bg-light mb-4 mt-3">
                        <h2 className="h6 fw-bold mb-2">{t('res.new.summaryTitle')}</h2>
                        <p className="mb-1"><strong>{t('res.new.car')}</strong> {carName}</p>
                        <p className="mb-1">
                          <strong>{t('res.new.pickupReturn')}</strong>{' '}
                          {formatWallDateTime(startIso, i18n.language)}
                          {' → '}
                          {formatWallDateTime(endIso, i18n.language)}
                        </p>
                        {quote.pickupLocation ? (
                          <p className="mb-1">
                            <strong>{t('res.new.location')}</strong> {quote.pickupLocation}
                          </p>
                        ) : null}
                        {estimatedTotal != null ? (
                          <p className="mb-0"><strong>{t('res.new.total')}</strong> {formatPrice(estimatedTotal)}</p>
                        ) : null}
                      </div>

                      <div className="border rounded-3 p-3 bg-light mb-3">
                        <h2 className="h6 fw-bold mb-2">{t('res.new.account.title')}</h2>
                        <p className="mb-1">
                          <strong>{t('res.new.account.name')}</strong>{' '}
                          {userQuery.data?.forename} {userQuery.data?.surname}
                        </p>
                        <p className="mb-0">
                          <strong>{t('res.new.account.email')}</strong> {userQuery.data?.email}
                        </p>
                      </div>

                      {isOwnCar ? (
                        <div className="alert alert-warning" role="alert">
                          {t('error.byCode.reservation.rider.cannotReserveOwnListing')}
                        </div>
                      ) : null}

                      <div className="d-flex gap-2 mt-2">
                        <Link
                          to={carDetailLink?.pathname ?? paths.search}
                          state={carDetailLink?.state}
                          className="btn btn-outline-secondary w-50"
                        >
                          {t('res.new.back')}
                        </Link>
                        <button
                          type="button"
                          className="btn btn-primary w-50"
                          disabled={submitting || isOwnCar}
                          onClick={onSubmit}
                        >
                          {submitting ? t('res.new.submitting') : t('res.new.confirm')}
                        </button>
                      </div>
                    </>
                  )}
                </>
              )}
            </div>
          </div>
        </div>
      </div>

      <DocumentPromptModal
        id="reservationMissingDocsModal"
        title={t('res.new.docs.title')}
        licenseLabel={t('res.new.docs.license')}
        identityLabel={t('res.new.docs.identity')}
        uploadedSlotMessage={t('res.new.docs.uploaded')}
        licensePending={!licenseUploaded}
        identityPending={!identityUploaded}
        hideLicenseSlot={licenseUploaded}
        hideIdentitySlot={identityUploaded}
        cancelLabel={t('res.new.docs.cancel')}
        confirmLabel={t('res.new.docs.save')}
        errorId="reservationMissingDocsError"
        open={docsModalOpen}
        onOpenChange={setDocsModalOpen}
        error={docsError ?? undefined}
        onLicenseChange={setPendingLicenseFile}
        onIdentityChange={setPendingIdentityFile}
        onConfirm={() => void onSaveDocs()}
        confirmButtonClass="btn btn-primary"
        confirmDisabled={docsSaving}
      >
        <p className="mb-2 text-secondary text-center">{t('res.new.docs.modalBody')}</p>
        <p className="mb-3 text-secondary text-center">{t('res.new.docs.modalBodyFormats')}</p>
      </DocumentPromptModal>
    </div>
  );
}
