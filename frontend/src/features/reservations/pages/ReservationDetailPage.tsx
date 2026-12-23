import { useCallback, useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiErrorView, BreadcrumbTrail, ConfirmModal, FlatpickrDateInput, LoadingBlock, ReceiptUploadPicker, ReviewImageInput, StarRatingInput, Avatar, AuthenticatedImg, displayedUser } from '../../../components/ryden';
import { wallTodayYmd } from '../../../i18n/dateFormat';
import {
  getUserContact,
  idFromUri,
  listReviews,
  patchReservation,
  postReview,
  submitPaymentReceipt,
  uploadReceipt,
} from '../api';
import ReservationChatPanel from '../components/ReservationChatPanel';
import ReservationDetailsList from '../components/ReservationDetailsList';
import ReservationReceiptCard from '../components/ReservationReceiptCard';
import ReservationReviewItem from '../components/ReservationReviewItem';
import { editableDayRanges, fitsEditableDays } from '../editableDays';
import { reservationQueries } from '../queryKeys';
import { formatDateTime, formatPrice } from '../format';
import { isChatAvailable } from '../reservationChat';
import ForbiddenPage from '../../../pages/ForbiddenPage';
import { paths, ownerReservationsCar } from '../../../routes/paths';
import { carDetailTo, publicProfileTo, type ReservationDetailLocationState } from '../../../routes/navigationState';
import { ApiError } from '../../../api/client';
import { resolveResourceUri } from '../../../api/resourceUri';
import { receiptUploadError, reservationActionError } from '../reservationError';
import {
  availableActions,
  cancelRefundNotice,
  cancelStatusFor,
  isRefundPending,
  otherParticipantUri,
  sideOf,
  type Side,
} from '../reservationActions';
import { useCurrentUser } from '../useCurrentUser';
import {
  isMaxBillableViolated,
  isMinRentalDaysViolated,
  quoteReservation,
  toBookableSegments,
} from '../../browse/detailReservationFormLogic';
import { useCarBookableSegments } from '../../browse/hooks';
import { refreshCurrentUser } from '../../../session/sessionStore';
import type { ReviewDto } from '../types';

import { useClientConfig } from '../../../api/clientConfig';

/** Where the review invite mails land (`/my-reservations/{id}#review`). */
const REVIEW_ANCHOR = '#review';

type ActionErrorArea = 'actions' | 'review';

function userAlreadyReviewed(reviews: ReviewDto[], side: Side): boolean {
  if (side === 'none') return true;
  const expectRider = side === 'rider';
  return reviews.some((r) => r.madeByRider === expectRider);
}

function DocumentStatusLine({ document, validated }: { document: 'license' | 'identity'; validated: boolean }) {
  const { t } = useTranslation();
  return (
    <p className="mb-1">
      <span className="text-secondary">{t(`res.detail.counterparty.${document}`)}: </span>
      {t(`res.detail.counterparty.${document}${validated ? 'Validated' : 'NotValidated'}`)}
    </p>
  );
}

export default function ReservationDetailPage() {
  const { t } = useTranslation();
  const { maxBillableDays, review: reviewConfig } = useClientConfig();
  const { commentMaxLength: reviewCommentMaxLength, autoSkipDays: reviewWindowDays } = reviewConfig;
  const { id } = useParams<{ id: string }>();
  const location = useLocation();
  const reservationSelfFromNav = (location.state as ReservationDetailLocationState | null)?.reservationSelf;
  const [searchParams, setSearchParams] = useSearchParams();
  const fromCarId = searchParams.get('fromCar');
  const queryClient = useQueryClient();
  const { uri: myUri, isAuthenticated } = useCurrentUser();

  const reservationUri = resolveResourceUri({
    stateUri: reservationSelfFromNav,
    querySelf: searchParams.get('self'),
    routeId: id,
    collection: 'reservations',
  });

  const reservationQuery = useQuery({
    ...reservationQueries.detail(reservationUri),
    enabled: Boolean(reservationUri && isAuthenticated),
  });

  const reservation = reservationQuery.data;
  const side: Side = reservation && myUri ? sideOf(reservation, myUri) : 'none';
  const actions = reservation ? availableActions(reservation, side, new Date(), reviewWindowDays) : null;
  const chatAvailable = reservation ? isChatAvailable(reservation) : false;

  const reservationInfoAlert = useMemo(() => {
    if (!reservation) return null;
    const status = reservation.status;
    if (status === 'pending' && side === 'owner') return t('res.detail.alert.pendingPaymentOwner');
    if (status.startsWith('cancelled')) return t('res.detail.alert.cancelled');
    if (status === 'started') return t('res.detail.alert.inProgress');
    if (status === 'finished') return t('res.detail.alert.finished');
    return null;
  }, [reservation, side, t]);

  const carQuery = useQuery(reservationQueries.car(reservation?.links?.car));

  // The rider gets the street number once their payment receipt is in; the owner always has it.
  const pickupQuery = useQuery(
    reservationQueries.pickup(
      side === 'none' ? null : reservation?.links.availability,
      side !== 'rider' || Boolean(reservation?.hasPaymentReceipt),
    ),
  );
  const neighborhoodQuery = useQuery(reservationQueries.neighborhood(pickupQuery.data?.links.neighborhood));

  const counterpartyUri = reservation ? otherParticipantUri(reservation, side) : null;

  const counterpartyQuery = useQuery({
    queryKey: ['reservations', 'detail', 'contact', counterpartyUri],
    queryFn: () => getUserContact(counterpartyUri as string).then((r) => r.data),
    enabled: Boolean(counterpartyUri),
  });

  const reviewsUri = reservation?.links?.reviews;
  const reviewsQuery = useQuery({
    queryKey: ['reservations', 'detail', 'reviews', reviewsUri],
    queryFn: () => listReviews(reviewsUri as string).then((r) => r.data ?? []),
    enabled: Boolean(reviewsUri),
  });

  const reviews = reviewsQuery.data ?? [];
  // Without the reviews already written there is no telling whether this side still owes one.
  const showReviewForm = Boolean(actions?.canReview && reviewsQuery.data && !userAlreadyReviewed(reviews, side));
  // The review invite mails link to #review; the router does not scroll to a hash by itself.
  useEffect(() => {
    if (showReviewForm && location.hash === REVIEW_ANCHOR) {
      document.getElementById(REVIEW_ANCHOR.slice(1))?.scrollIntoView();
    }
  }, [showReviewForm, location.hash]);

  const [actionError, setActionError] = useState<{ area: ActionErrorArea; message: string } | null>(null);
  const [uploadConflict, setUploadConflict] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  // The date edit lives in the URL (?edit=dates), so a reload keeps it open. Until a day is picked,
  // each field shows the reservation's own day in the business zone. An end before the start is no end.
  const editDatesOpen = searchParams.get('edit') === 'dates';
  const setEditDatesOpen = useCallback(
    (open: boolean) => {
      // Keeps the navigation state, so the page still follows the reservation link it came with.
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (open) next.set('edit', 'dates');
          else next.delete('edit');
          return next;
        },
        { state: location.state },
      );
    },
    [setSearchParams, location.state],
  );
  const [pickedStart, setPickedStart] = useState('');
  const [pickedEnd, setPickedEnd] = useState('');
  const ownStart = reservation ? wallTodayYmd(new Date(reservation.startDate)) : '';
  const ownEnd = reservation ? wallTodayYmd(new Date(reservation.endDate)) : '';
  const editStart = pickedStart || ownStart;
  const chosenEnd = pickedEnd || ownEnd;
  const editEnd = chosenEnd < editStart ? '' : chosenEnd;

  // Until the bookable days load (or if they fail), any day can be picked and the server has the last word.
  const segmentsQuery = useCarBookableSegments(
    editDatesOpen && actions?.canEditDates ? carQuery.data?.links?.['bookable-segments'] : undefined,
  );
  const segments = useMemo(
    () => (segmentsQuery.data ? toBookableSegments(segmentsQuery.data) : undefined),
    [segmentsQuery.data],
  );
  const editableDays = useMemo(
    () => (segments ? editableDayRanges(segments, { from: ownStart, to: ownEnd }) : undefined),
    [segments, ownStart, ownEnd],
  );
  // The stay has no gaps: its end is in the same range as its start.
  const editableEndDays = useMemo(
    () => editableDays?.filter((range) => range.from <= editStart && editStart <= range.to),
    [editableDays, editStart],
  );
  const minimumRentalDays = carQuery.data?.minimumRentalDays;
  let editDatesProblem: string | null = null;
  if (editableDays && !fitsEditableDays(editStart, editEnd, editableDays)) {
    editDatesProblem = t('res.detail.datesNotFree');
  } else if (isMinRentalDaysViolated(editStart, editEnd, minimumRentalDays)) {
    editDatesProblem = t('validation.reservationForm.minRentalDays', { count: minimumRentalDays });
  } else if (isMaxBillableViolated(editStart, editEnd, maxBillableDays)) {
    editDatesProblem = t('validation.reservationForm.maxBillableDays', { days: maxBillableDays });
  }
  // Exact, or null: the API does not price the days this reservation already takes.
  const editedTotal = segments && !editDatesProblem ? quoteReservation(editStart, editEnd, segments).total : null;

  const [reviewRating, setReviewRating] = useState(5);
  const [reviewComment, setReviewComment] = useState('');
  const [reviewImage, setReviewImage] = useState<File | null>(null);
  const [cancelModalOpen, setCancelModalOpen] = useState(false);
  const [returnModalOpen, setReturnModalOpen] = useState(false);
  // The open chat lives in the URL (?chat=open), which is also where the chat mails link to.
  const chatExpanded = searchParams.get('chat') === 'open';
  const setChatExpanded = useCallback(
    (open: boolean) => {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (open) next.set('chat', 'open');
          else next.delete('chat');
          return next;
        },
        { state: location.state },
      );
    },
    [setSearchParams, location.state],
  );

  const carId = reservation ? idFromUri(reservation.links?.car) : null;
  const carSelf = reservation?.links?.car ?? null;
  const carDetailLink = carId ? carDetailTo(carId, carSelf) : null;
  const carCoverUri = carQuery.data?.links?.cover ?? null;
  const counterpartyShown = displayedUser(counterpartyQuery.data, t('res.detail.deletedUser'));
  const counterpartyAvatarUrl = counterpartyShown.avatarUrl;
  const counterpartyId = counterpartyQuery.data?.links?.self
    ? idFromUri(counterpartyQuery.data.links.self)
    : null;
  const counterpartyProfileLink = counterpartyId
    ? publicProfileTo(counterpartyId, counterpartyQuery.data?.links?.self)
    : null;

  const paymentReceiptDownloadLink =
    reservation?.hasPaymentReceipt && reservation.links['payment-receipt']
      ? reservation.links['payment-receipt']
      : null;
  const refundReceiptDownloadLink =
    reservation?.hasRefundReceipt && reservation.links['refund-receipt']
      ? reservation.links['refund-receipt']
      : null;

  const invalidate = async () => {
    await queryClient.invalidateQueries({ queryKey: ['reservations'] });
  };

  const runAction = async (area: ActionErrorArea, fn: () => Promise<void>) => {
    setBusy(true);
    setActionError(null);
    setUploadConflict(null);
    setNotice(null);
    try {
      await fn();
      await invalidate();
    } catch (err) {
      setActionError({ area, message: reservationActionError(t, err, 'detail') });
    } finally {
      setBusy(false);
    }
  };

  const onCancel = () => {
    if (!reservation || side === 'none') return;
    setCancelModalOpen(false);
    void runAction('actions', async () => {
      await patchReservation(reservation.links.self, { status: cancelStatusFor(side) });
      setNotice(t('res.detail.cancelledNotice'));
    });
  };

  const onMarkReturned = () => {
    if (!reservation) return;
    setReturnModalOpen(false);
    void runAction('actions', async () => {
      await patchReservation(reservation.links.self, { carReturned: true });
      setNotice(t('res.detail.markReturnedNotice'));
    });
  };

  const onSaveDates = () => {
    if (!reservation || !editStart || !editEnd) return;
    void runAction('actions', async () => {
      // Only the days: the API gives each one the handover time the owner offers for it now.
      const saved = await patchReservation(reservation.links.self, { startDate: editStart, endDate: editEnd });
      setEditDatesOpen(false);
      setNotice(t('res.detail.datesSavedNotice', { total: formatPrice(saved.data.totalPrice) }));
      // The editor is closing: the days are only marked stale, and read again the next time they are needed.
      await queryClient.invalidateQueries({ queryKey: ['browse', 'bookable-segments'], refetchType: 'none' });
    });
  };

  const onUploadReceipt = async (kind: 'payment' | 'refund', file: File) => {
    if (!reservation) throw new Error('missing reservation');
    const refundUri = reservation.links['refund-receipt'];
    if (kind === 'refund' && !refundUri) throw new Error('missing refund-receipt link');
    const reload = async () => {
      // The banner of a blocked owner counts the refund proofs still owed.
      if (kind === 'refund') refreshCurrentUser();
      await invalidate();
    };
    setBusy(true);
    setActionError(null);
    setUploadConflict(null);
    setNotice(null);
    try {
      if (kind === 'payment') {
        await submitPaymentReceipt(reservation.links, file);
      } else {
        await uploadReceipt(refundUri as string, file);
      }
      await reload();
      setNotice(t('res.confirmation.uploadSuccess'));
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        setUploadConflict(describeUploadError(err));
        await reload();
      }
      throw err;
    } finally {
      setBusy(false);
    }
  };

  const describeUploadError = (err: unknown) => receiptUploadError(t, err);

  const onSubmitReview = () => {
    if (!reviewsUri || !reservation?.links?.self) return;
    if (reviewComment.length > reviewCommentMaxLength) {
      setActionError({ area: 'review', message: t('res.review.commentTooLong', { max: reviewCommentMaxLength }) });
      return;
    }
    void runAction('review', async () => {
      await postReview(reservation.links.self, {
        rating: reviewRating,
        comment: reviewComment,
        image: reviewImage,
      });
      setReviewComment('');
      setReviewImage(null);
      setNotice(t('res.review.success'));
    });
  };

  const transmissionLabel = useMemo(() => {
    const key = carQuery.data?.transmission;
    return key ? t(`res.car.transmission.${key}` as const) : null;
  }, [carQuery.data?.transmission, t]);

  const powertrainLabel = useMemo(() => {
    const key = carQuery.data?.powertrain;
    return key ? t(`res.car.powertrain.${key}` as const) : null;
  }, [carQuery.data?.powertrain, t]);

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

  if (!id) {
    return (
      <div className="container py-4">
        <div className="alert alert-warning" role="alert">{t('res.detail.notFound')}</div>
      </div>
    );
  }

  if (reservationQuery.isLoading) {
    return (
      <div className="container py-4">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }

  if (reservationQuery.isError) {
    return (
      <ApiErrorView
        error={reservationQuery.error}
        onRetry={() => void reservationQuery.refetch()}
        backHref={paths.myReservations}
        backLabel={t('res.list.title')}
      />
    );
  }

  if (!reservation) {
    return (
      <div className="container py-4">
        <div className="alert alert-danger" role="alert">{t('res.detail.error')}</div>
        <Link to={paths.myReservations} className="btn btn-link">{t('res.list.title')}</Link>
      </div>
    );
  }

  if (side === 'none') {
    return <ForbiddenPage />;
  }

  const carLabel = carQuery.data ? `${carQuery.data.brandName} ${carQuery.data.modelName}` : '';
  const refundNotice = cancelRefundNotice(reservation, side);
  const actionErrorIn = (area: ActionErrorArea, className: string) =>
    actionError?.area === area ? (
      <div className={`alert alert-danger ${className}`} role="alert">{actionError.message}</div>
    ) : null;

  return (
    <div className="container pt-5 pb-4">
      {fromCarId ? (
        <BreadcrumbTrail
          homeLabel={t('res.list.ownerTitle')}
          homeHref={paths.ownerReservations}
          midLabel={carLabel}
          midHref={ownerReservationsCar(fromCarId)}
          currentLabel={t('res.detail.title')}
        />
      ) : (
        <BreadcrumbTrail
          homeLabel={side === 'owner' ? t('res.list.ownerTitle') : t('res.list.title')}
          homeHref={side === 'owner' ? paths.ownerReservations : paths.myReservations}
          currentLabel={carLabel || t('res.detail.title')}
        />
      )}

      <section className="reservation-management-header mb-4">
        <h1 className="h3 fw-bold mb-2">{t('res.detail.title')}</h1>
        <p className="text-secondary mb-0">{t('res.detail.subheading')}</p>
      </section>

      <div className="row g-4 align-items-start">
        <div className="col-lg-8">
          {uploadConflict && !actions?.canUploadPayment && !actions?.canUploadRefund ? (
            <div className="alert alert-danger mb-4" role="alert">{uploadConflict}</div>
          ) : null}

          {side === 'rider' && actions?.canUploadPayment ? (
            <section className="card ry-glass-flat ry-glass-warning rounded-4 mb-4">
              <div className="card-body p-4">
                <h2 className="h5 fw-semibold mb-3">
                  <i className="bi bi-clock text-primary me-1" aria-hidden="true"></i>
                  {t('res.detail.payment.title')}
                </h2>
                <p className="text-secondary mb-3">{t('res.detail.payment.intro')}</p>
                {counterpartyQuery.data?.cbu ? (
                  <p className="mb-3">
                    <span className="fw-semibold">{t('res.detail.payment.cbu')}</span> {counterpartyQuery.data.cbu}
                  </p>
                ) : null}
                {reservation.paymentProofDeadlineAt ? (
                  <p className="mb-3">
                    <span className="fw-semibold">{t('res.detail.payment.deadline')}</span>{' '}
                    {formatDateTime(reservation.paymentProofDeadlineAt)}
                  </p>
                ) : null}
                <label className="form-label small mb-1" htmlFor="paymentFile">
                  {t('res.detail.uploadPayment')}
                </label>
                <ReceiptUploadPicker
                  id="paymentFile"
                  busy={busy}
                  onConfirm={(file) => onUploadReceipt('payment', file)}
                  describeUploadError={describeUploadError}
                />
              </div>
            </section>
          ) : null}

          {side === 'rider' && reservation.hasPaymentReceipt ? (
            <ReservationReceiptCard
              title={t('res.detail.payment.riderTitle')}
              downloadUri={paymentReceiptDownloadLink}
            />
          ) : null}

          {side === 'owner'
          && reservation.hasPaymentReceipt
          && ['accepted', 'started', 'finished'].includes(reservation.status) ? (
            <ReservationReceiptCard
              title={t('res.detail.payment.ownerTitle')}
              downloadUri={paymentReceiptDownloadLink}
            />
          ) : null}

          {actions?.canUploadRefund ? (
            <section className="card ry-glass-flat rounded-4 mb-4">
              <div className="card-body p-4">
                <h2 className="h5 fw-semibold mb-3">{t('res.detail.refund.ownerTitle')}</h2>
                <p className="text-secondary mb-3">{t('res.detail.refund.ownerIntro')}</p>
                {counterpartyQuery.data?.cbu ? (
                  <p className="mb-3">
                    <span className="fw-semibold">{t('res.detail.refund.cbu')}</span> {counterpartyQuery.data.cbu}
                  </p>
                ) : null}
                {counterpartyQuery.data?.email && !counterpartyQuery.data.cbu ? (
                  <p className="mb-3">{t('res.detail.refund.noCbu')}</p>
                ) : null}
                {reservation.refundProofDeadlineAt ? (
                  <p className="mb-3">
                    <span className="fw-semibold">{t('res.detail.refund.deadline')}</span>{' '}
                    {formatDateTime(reservation.refundProofDeadlineAt)}
                  </p>
                ) : null}
                <label className="form-label small mb-1" htmlFor="refundFile">
                  {t('res.detail.uploadRefund')}
                </label>
                <ReceiptUploadPicker
                  id="refundFile"
                  busy={busy}
                  onConfirm={(file) => onUploadReceipt('refund', file)}
                  describeUploadError={describeUploadError}
                />
              </div>
            </section>
          ) : null}

          {side === 'rider' && isRefundPending(reservation) ? (
            <section className="card ry-glass-flat rounded-4 mb-4">
              <div className="card-body p-4">
                <h2 className="h5 fw-semibold mb-2">{t('res.detail.refund.riderWaitingTitle')}</h2>
                <p className="text-secondary small mb-0">{t('res.detail.refund.riderWaitingIntro')}</p>
              </div>
            </section>
          ) : null}

          {reservation.hasRefundReceipt ? (
            <ReservationReceiptCard
              title={side === 'owner' ? t('res.detail.refund.ownerUploadedTitle') : t('res.detail.refund.riderTitle')}
              downloadUri={refundReceiptDownloadLink}
            />
          ) : null}

          <section className="ry-glass-flat rounded-4 p-4 mb-4">
            <h2 className="h5 fw-semibold mb-3">{t('res.detail.carSummaryTitle')}</h2>
            <div className="d-flex flex-column flex-md-row gap-3 align-items-start">
              <div className="reservation-detail-car-media rounded-3 overflow-hidden border">
                {carCoverUri ? (
                  <AuthenticatedImg
                    src={carCoverUri}
                    size="thumb"
                    alt={carLabel || t('res.detail.carSummaryTitle')}
                    className="w-100 h-100"
                    style={{ objectFit: 'cover' }}
                    fallback={
                      <div className="w-100 h-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary">
                        <i className="bi bi-car-front fs-1" aria-hidden="true"></i>
                      </div>
                    }
                  />
                ) : (
                  <div className="w-100 h-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary">
                    <i className="bi bi-car-front fs-1" aria-hidden="true"></i>
                  </div>
                )}
              </div>
              <div className="min-w-0">
                {carQuery.isLoading ? (
                  <LoadingBlock variant="inline" />
                ) : carQuery.isError || !carQuery.data ? (
                  <p className="text-secondary mb-0" role="alert">{t('res.detail.carLoadError')}</p>
                ) : (
                  <>
                    <p className="fw-semibold mb-1">
                      {carQuery.data.brandName} {carQuery.data.modelName}
                    </p>
                    {(transmissionLabel || powertrainLabel) ? (
                      <div className="d-flex flex-wrap gap-2 mb-2">
                        {transmissionLabel ? <span className="badge text-bg-light border">{transmissionLabel}</span> : null}
                        {powertrainLabel ? <span className="badge text-bg-light border">{powertrainLabel}</span> : null}
                      </div>
                    ) : null}
                    {carDetailLink ? (
                      <Link
                        to={carDetailLink.pathname}
                        state={carDetailLink.state}
                        className="btn btn-outline-primary btn-sm"
                      >
                        {t('res.detail.viewCar')}
                      </Link>
                    ) : null}
                  </>
                )}
              </div>
            </div>
          </section>

          <ReservationDetailsList
            reservation={reservation}
            pickup={pickupQuery.data}
            neighborhood={neighborhoodQuery.data?.name}
          />

          {reviews.length > 0 ? (
            <section className="ry-glass-flat rounded-4 p-4 mt-4">
              <h2 className="h5 fw-semibold mb-3">{t('res.review.existing')}</h2>
              <div className="d-flex flex-column gap-3">
                {reviews.map((review) => (
                  <ReservationReviewItem key={review.links.self} review={review} />
                ))}
              </div>
            </section>
          ) : null}

          {reviewsQuery.isLoadingError ? (
            <div className="alert alert-danger d-flex flex-wrap align-items-center gap-2 mt-4" role="alert">
              <span className="me-auto">{t('res.review.loadError')}</span>
              <button
                type="button"
                className="btn btn-sm btn-outline-secondary"
                onClick={() => void reviewsQuery.refetch()}
              >
                {t('apiError.retry')}
              </button>
            </div>
          ) : null}

          {showReviewForm ? (
            <section id={REVIEW_ANCHOR.slice(1)} className="ry-glass-flat rounded-4 p-4 mt-4">
              <h2 className="h5 fw-semibold mb-2">
                {t(side === 'owner' ? 'res.review.titleOwner' : 'res.review.titleRider')}
              </h2>
              <p className="text-secondary small mb-2">
                {t(side === 'owner' ? 'res.review.introOwner' : 'res.review.introRider')}
              </p>
              <p className="text-secondary small mb-3">
                {t(side === 'owner' ? 'res.review.autoSkipNoticeOwner' : 'res.review.autoSkipNoticeRider')}
              </p>
              <div className="mb-3">
                <label className="form-label small">{t('res.review.rating')}</label>
                <StarRatingInput id="reviewRating" value={reviewRating} onChange={setReviewRating} />
              </div>
              <div className="mb-3">
                <label className="form-label small" htmlFor="reviewComment">{t('res.review.comment')}</label>
                <textarea
                  id="reviewComment"
                  className="form-control form-control-sm"
                  rows={3}
                  maxLength={reviewCommentMaxLength}
                  value={reviewComment}
                  onChange={(e) => setReviewComment(e.target.value)}
                />
                <div className="form-text">
                  {t('res.review.commentCounter', { count: reviewComment.length, max: reviewCommentMaxLength })}
                </div>
              </div>
              <div className="mb-3">
                <span className="form-label small d-block">{t('res.review.image')}</span>
                <ReviewImageInput id="reviewImage" value={reviewImage} onChange={setReviewImage} />
              </div>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                disabled={busy}
                onClick={() => onSubmitReview()}
              >
                {busy ? t('res.review.submitting') : t('res.review.submit')}
              </button>
              {actionErrorIn('review', 'py-2 small mt-3 mb-0')}
            </section>
          ) : null}
        </div>

        <div className="col-lg-4">
          <aside className="card ry-glass-flat rounded-4 reservation-detail-sticky">
            <div className="card-body p-4">
              <div className="reservation-price-compact mb-3">
                <span className="reservation-card__meta-label mb-0">{t('res.detail.total')}</span>
                <span className="h2 fw-bold text-primary mb-0">{formatPrice(reservation.totalPrice)}</span>
              </div>

              {chatAvailable ? (
                <button
                  type="button"
                  className="btn btn-primary w-100 mb-3"
                  onClick={() => setChatExpanded(true)}
                >
                  {t('res.detail.openChat')}
                </button>
              ) : null}

              {counterpartyQuery.data ? (
                <section className="card ry-glass-flat shadow-none rounded-4 mb-3 counterparty-summary-card">
                  <div className="card-body p-4">
                    <h2 className="h6 fw-semibold mb-3">
                      {side === 'rider'
                        ? t('res.detail.counterparty.ownerTitle')
                        : t('res.detail.counterparty.riderTitle')}
                    </h2>
                    <div className="counterparty-summary-card__identity d-flex align-items-center gap-2 mb-3">
                      {counterpartyProfileLink ? (
                        <Link
                          to={counterpartyProfileLink.pathname}
                          state={counterpartyProfileLink.state}
                          className="text-decoration-none"
                          aria-label={counterpartyShown.name}
                        >
                          <Avatar
                            src={counterpartyAvatarUrl}
                            forename={counterpartyShown.forename}
                            surname={counterpartyShown.surname}
                            className="rounded-circle border flex-shrink-0 counterparty-summary-card__avatar"
                            imgClassName="rounded-circle border flex-shrink-0 counterparty-summary-card__avatar"
                            placeholderClassName="rounded-circle border flex-shrink-0 counterparty-summary-card__avatar counterparty-summary-card__avatar--placeholder d-flex align-items-center justify-content-center"
                            barePhoto
                            iconFallback
                          />
                        </Link>
                      ) : null}
                      <p className="mb-0 fw-semibold">
                        {counterpartyShown.name}
                      </p>
                    </div>
                    {counterpartyQuery.data.email ? (
                      <p className="small mb-1 counterparty-summary-card__email-wrap">
                        <span className="text-secondary">{t('res.detail.counterparty.email')}: </span>
                        <a href={`mailto:${counterpartyQuery.data.email}`} className="counterparty-summary-card__email-link">
                          {counterpartyQuery.data.email}
                        </a>
                      </p>
                    ) : null}
                    {counterpartyQuery.data.phoneNumber ? (
                      <p className="small mb-2">
                        <span className="text-secondary">{t('res.detail.counterparty.phone')}: </span>
                        <a href={`tel:${counterpartyQuery.data.phoneNumber}`}>{counterpartyQuery.data.phoneNumber}</a>
                      </p>
                    ) : null}
                    {!counterpartyQuery.data.deleted ? (
                      <div className="small mb-3">
                        <DocumentStatusLine document="license" validated={counterpartyQuery.data.licenseValidated} />
                        <DocumentStatusLine document="identity" validated={counterpartyQuery.data.identityValidated} />
                      </div>
                    ) : null}
                    {counterpartyProfileLink ? (
                      <Link
                        to={counterpartyProfileLink.pathname}
                        state={counterpartyProfileLink.state}
                        className="btn btn-outline-secondary btn-sm"
                      >
                        {t('res.detail.counterparty.viewProfile')}
                      </Link>
                    ) : null}
                  </div>
                </section>
              ) : null}

              {reservationInfoAlert ? (
                <div className="alert alert-info small mb-3">
                  <p className="mb-0">{reservationInfoAlert}</p>
                </div>
              ) : null}

              {/* Success next to the actions that caused it; a live region so it is announced. */}
              <div role="status">
                {notice ? <div className="alert alert-success py-2 small mb-3">{notice}</div> : null}
              </div>
              {actionErrorIn('actions', 'py-2 small mb-3')}

              <div className="d-flex flex-column gap-2">
              {actions?.canEditDates ? (
                <>
                  {!editDatesOpen ? (
                    <button
                      type="button"
                      className="btn btn-outline-primary w-100"
                      disabled={busy}
                      onClick={() => {
                        setPickedStart('');
                        setPickedEnd('');
                        setEditDatesOpen(true);
                      }}
                    >
                      <i className="bi bi-calendar-event me-2" aria-hidden="true"></i>{t('res.detail.editDates')}
                    </button>
                  ) : (
                    <div className="border rounded-3 p-3 bg-light">
                      <p className="small fw-semibold mb-2">{t('res.detail.editDatesTitle')}</p>
                      <label className="form-label small" htmlFor="editStart">{t('res.detail.newStart')}</label>
                      <FlatpickrDateInput
                        id="editStart"
                        className="form-control mb-2"
                        value={editStart}
                        minDate="today"
                        enabledRanges={editableDays}
                        onChange={setPickedStart}
                      />
                      <label className="form-label small" htmlFor="editEnd">{t('res.detail.newEnd')}</label>
                      <FlatpickrDateInput
                        id="editEnd"
                        className="form-control mb-3"
                        value={editEnd}
                        minDate={editStart || 'today'}
                        enabledRanges={editableEndDays}
                        onChange={setPickedEnd}
                      />
                      {editDatesProblem ? (
                        <div className="alert alert-warning py-2 small mb-3" role="alert">{editDatesProblem}</div>
                      ) : null}
                      {editedTotal != null ? (
                        <p className="small mb-1">
                          {t('res.detail.datesNewTotal')} <strong>{formatPrice(editedTotal)}</strong>
                        </p>
                      ) : null}
                      <p className="small text-secondary mb-3">{t('res.detail.datesRecalculated')}</p>
                      <div className="d-flex flex-wrap gap-2">
                        <button
                          type="button"
                          className="btn btn-primary flex-fill"
                          disabled={busy || !editEnd || editDatesProblem != null}
                          onClick={onSaveDates}
                        >
                          {t('res.detail.saveDates')}
                        </button>
                        <button
                          type="button"
                          className="btn btn-outline-secondary flex-fill"
                          onClick={() => setEditDatesOpen(false)}
                        >
                          {t('res.detail.cancelEdit')}
                        </button>
                      </div>
                    </div>
                  )}
                </>
              ) : null}

              {actions?.canMarkReturned ? (
                <button
                  type="button"
                  className="btn btn-primary w-100"
                  disabled={busy}
                  onClick={() => setReturnModalOpen(true)}
                >
                  <i className="bi bi-check2-circle me-2" aria-hidden="true"></i>{t('res.detail.markReturned')}
                </button>
              ) : null}

              {actions?.canCancel ? (
                <button
                  type="button"
                  className="btn btn-outline-danger w-100"
                  disabled={busy}
                  onClick={() => setCancelModalOpen(true)}
                >
                  <i className="bi bi-x-circle me-2" aria-hidden="true"></i>{t('res.detail.cancelAction')}
                </button>
              ) : null}
              </div>
            </div>
          </aside>
        </div>
      </div>

      <ConfirmModal
        id="reservationCancelModal"
        title={t('res.detail.cancelModalTitle')}
        message={t('res.detail.cancelModalMessage')}
        action="#"
        cancelLabel={t('res.detail.cancelModalBack')}
        confirmLabel={t('res.detail.cancelAction')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        open={cancelModalOpen}
        onOpenChange={setCancelModalOpen}
        onSubmit={(e) => {
          e.preventDefault();
          onCancel();
        }}
      >
        {refundNotice ? (
          <p className="modal__message">
            {t(refundNotice === 'owner' ? 'res.detail.cancelModalRefundOwner' : 'res.detail.cancelModalRefundRider')}
          </p>
        ) : null}
      </ConfirmModal>

      <ConfirmModal
        id="reservationReturnModal"
        title={t('res.detail.markReturnedTitle')}
        message={t('res.detail.markReturnedConfirm')}
        action="#"
        cancelLabel={t('res.detail.cancelEdit')}
        confirmLabel={t('res.detail.markReturned')}
        open={returnModalOpen}
        onOpenChange={setReturnModalOpen}
        onSubmit={(e) => {
          e.preventDefault();
          onMarkReturned();
        }}
      />

      {chatAvailable && reservation ? (
        <ReservationChatPanel
          reservation={reservation}
          expanded={chatExpanded}
          onExpandedChange={setChatExpanded}
          counterparty={
            counterpartyQuery.data
              ? {
                  name: counterpartyShown.name,
                  forename: counterpartyShown.forename,
                  surname: counterpartyShown.surname,
                  avatarUrl: counterpartyAvatarUrl,
                }
              : undefined
          }
        />
      ) : null}
    </div>
  );
}
