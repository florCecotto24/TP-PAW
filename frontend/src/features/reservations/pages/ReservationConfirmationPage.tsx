import { useState } from 'react';
import { Trans, useTranslation } from 'react-i18next';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import BreadcrumbTrail from '../../../components/ryden/layout/BreadcrumbTrail';
import { carName as carNameOf } from '../../../i18n/carName';
import { ApiErrorView, LoadingBlock, ReceiptUploadPicker } from '../../../components/ryden';
import { getUserContact, idFromUri, submitPaymentReceipt } from '../api';
import { reservationQueries } from '../queryKeys';
import { formatDateTime, formatPrice } from '../format';
import { visibleDeadlines } from '../reservationActions';
import { receiptUploadError } from '../reservationError';
import { paths } from '../../../routes/paths';
import { carDetailTo, myReservationDetailTo, type ReservationConfirmationLocationState } from '../../../routes/navigationState';
import { resolveResourceUri } from '../../../api/resourceUri';
import { useSessionStore } from '../../../session/sessionStore';

/** Reservation confirmation: the thank-you and the payment receipt upload. */
export default function ReservationConfirmationPage() {
  const { t } = useTranslation();
  const { id } = useParams<{ id: string }>();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const reservationSelfFromNav = (location.state as ReservationConfirmationLocationState | null)?.reservationSelf;
  const queryClient = useQueryClient();
  const currentUser = useSessionStore((s) => s.currentUser);

  const reservationUri = resolveResourceUri({
    stateUri: reservationSelfFromNav,
    querySelf: searchParams.get('self'),
    routeId: id,
    collection: 'reservations',
  });
  const reservationQuery = useQuery(reservationQueries.detail(reservationUri));
  const reservation = reservationQuery.data;

  const carQuery = useQuery(reservationQueries.car(reservation?.links.car));
  const car = carQuery.data;
  const carName = car ? carNameOf(car, t) : '';

  const ownerUri = reservation?.links.owner;
  const ownerContactQuery = useQuery({
    queryKey: ['reservations', 'detail', 'contact', ownerUri],
    queryFn: () => getUserContact(ownerUri as string).then((r) => r.data),
    enabled: Boolean(ownerUri),
  });

  const [uploading, setUploading] = useState(false);
  const [uploadDone, setUploadDone] = useState(false);

  if (!id) {
    return (
      <div className="container py-5">
        <div className="alert alert-warning">{t('res.new.missingParams')}</div>
      </div>
    );
  }

  const onConfirmUpload = async (file: File) => {
    if (!reservation) throw new Error('missing reservation');
    setUploading(true);
    try {
      await submitPaymentReceipt(reservation.links, file);
      setUploadDone(true);
      await queryClient.invalidateQueries({ queryKey: ['reservations'] });
    } finally {
      setUploading(false);
    }
  };

  const heading = t('res.confirmation.title');
  const receiptUploadOpen = reservation?.status === 'pending';
  // A pending reservation with a receipt is one whose confirmation failed: the rider uploads again.
  const receiptUnconfirmed = !uploadDone && receiptUploadOpen && Boolean(reservation?.hasPaymentReceipt);
  const receiptUploaded = uploadDone || (Boolean(reservation?.hasPaymentReceipt) && !receiptUploadOpen);
  const paymentStillOwed = Boolean(reservation && visibleDeadlines(reservation).payment && !uploadDone);
  const ownerCbuLabel = ownerContactQuery.data?.cbu ?? '—';
  const carDetailLink = reservation?.links?.car
    ? carDetailTo(idFromUri(reservation.links.car) ?? '', reservation.links.car)
    : null;
  const reservationDetailLink = myReservationDetailTo(id, reservation?.links?.self, { role: 'rider' });

  if (reservationQuery.isError) {
    return (
      <ApiErrorView
        error={reservationQuery.error}
        onRetry={() => void reservationQuery.refetch()}
        backHref={paths.myReservations}
        backLabel={t('nav.myReservations')}
      />
    );
  }

  return (
    <div className="container py-5 reservation-confirmation">
      <BreadcrumbTrail
        homeLabel={t('nav.myReservations')}
        homeHref={paths.myReservations}
        currentLabel={heading}
      />
      <div className="row justify-content-center">
        <div className="col-md-9 col-lg-7">
          <div className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 p-md-5">
              {reservationQuery.isLoading ? (
                <LoadingBlock variant="page" className="py-3" />
              ) : !reservation ? (
                <div className="alert alert-danger">{t('res.detail.error')}</div>
              ) : (
                <>
                  <div className="text-center mb-4">
                    <h1 className="h3 fw-bold mb-3">{t('res.confirmation.heading')}</h1>
                    <p className="mb-2">
                      {t('res.confirmation.greeting', {
                        name: [currentUser?.forename, currentUser?.surname].filter(Boolean).join(' '),
                      })}
                    </p>
                    <p className="text-secondary mb-3">
                      <Trans
                        i18nKey="res.confirmation.contact"
                        values={{ car: carName, email: currentUser?.email ?? '' }}
                        components={{ strong: <strong /> }}
                      />
                    </p>
                    {paymentStillOwed ? (
                      <div className="small text-secondary mx-auto" style={{ maxWidth: '32rem' }}>
                        <p className="mb-0">
                          {t('res.confirmation.paymentProofNoticeUntil', {
                            deadline: formatDateTime(reservation.paymentProofDeadlineAt),
                          })}
                        </p>
                      </div>
                    ) : null}
                  </div>

                  <section className="ry-glass-flat ry-glass-warning rounded-4 p-3 p-md-4 mx-auto mb-4">
                    <article className="card ry-glass-flat shadow-none rounded-4 mb-4">
                      <div className="card-body p-4">
                        <h2 className="h5 fw-semibold mb-3">{t('res.confirmation.paymentInfoTitle')}</h2>
                        <div className="row g-3">
                          <div className="col-sm-6">
                            <p className="mb-1 small text-secondary">{t('res.confirmation.totalPrice')}</p>
                            <p className="mb-0 fw-medium text-primary h5">
                              {formatPrice(reservation.totalPrice)}
                            </p>
                          </div>
                          <div className="col-sm-6">
                            <p className="mb-1 small text-secondary">{t('res.confirmation.ownerCbu')}</p>
                            <p className="mb-0 fw-medium">{ownerCbuLabel}</p>
                          </div>
                        </div>
                      </div>
                    </article>

                    {receiptUploaded ? (
                      <p className="text-success small mb-0 text-center">
                        <i className="bi bi-check-circle-fill me-1" aria-hidden="true"></i>
                        {t('res.confirmation.uploadSuccess')}
                      </p>
                    ) : receiptUploadOpen ? (
                      <>
                        {receiptUnconfirmed ? (
                          <p className="small mb-2 text-center">{t('res.confirmation.receiptUnconfirmed')}</p>
                        ) : null}
                        <ReceiptUploadPicker
                          busy={uploading}
                          onConfirm={onConfirmUpload}
                          describeUploadError={(err) => receiptUploadError(t, err)}
                        />
                      </>
                    ) : (
                      <p className="text-secondary small mb-0 text-center">{t('res.confirmation.uploadClosed')}</p>
                    )}
                  </section>

                  <div className="d-flex flex-wrap justify-content-center align-items-center gap-2">
                    <Link
                      to={reservationDetailLink.pathname}
                      state={reservationDetailLink.state}
                      className="btn btn-sm btn-outline-primary px-3"
                    >
                      {t('res.confirmation.viewReservation')}
                    </Link>
                    {carDetailLink ? (
                      <Link
                        to={carDetailLink.pathname}
                        state={carDetailLink.state}
                        className="btn btn-sm btn-outline-secondary px-3"
                      >
                        {t('res.confirmation.viewCar')}
                      </Link>
                    ) : null}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
