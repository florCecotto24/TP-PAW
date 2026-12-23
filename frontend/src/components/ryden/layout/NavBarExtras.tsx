import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { paths, myReservationDetail } from '../../../routes/paths';
import { idFromUri } from '../../../api/uri';
import { CLIENT_CONFIG_FALLBACK, useClientConfigStore } from '../../../api/clientConfig';
import { formatDate } from '../../../i18n/dateFormat';
import { useOverdueRefundReservation } from '../../../features/reservations/hooks/useOverdueRefundReservation';
import Modal from '../primitives/Modal';
import type { UserDto } from '../../../api/types';

export interface BlockedUserBannerProps {
  blockReason?: UserDto['blockReason'];
  /** The reservation whose refund proof is the most overdue (`links.blocked-overdue-reservation`). */
  blockedOverdueReservationUri?: string | null;
  /** How many reservations have an overdue refund proof. */
  overdueRefundProofCount?: number;
}

/** "10/12/2026 – 12/12/2026", or a single date for a same-day reservation. */
function reservationDates(start: string, end: string, language: string): string {
  const from = formatDate(start, language);
  const to = formatDate(end, language);
  return from === to ? from : `${from} – ${to}`;
}

/**
 * Banner of a blocked account. A refund-overdue block names the most overdue reservation and how many more
 * there are; once every proof is in, it only says that the periodic sweep is about to lift the block. An admin block
 * is not lifted by uploading receipts, so it has no CTA and gives the support email instead.
 */
export function BlockedUserBanner({
  blockReason,
  blockedOverdueReservationUri,
  overdueRefundProofCount = 0,
}: BlockedUserBannerProps) {
  const { t, i18n } = useTranslation();
  const blockedByAdmin = blockReason === 'admin';
  const waitingForUnblock = blockReason === 'refund_overdue' && overdueRefundProofCount === 0;
  const supportEmail =
    useClientConfigStore((s) => s.config?.supportEmail) ?? CLIENT_CONFIG_FALLBACK.supportEmail;
  const overdueUri = blockedByAdmin ? null : blockedOverdueReservationUri;
  const overdue = useOverdueRefundReservation(overdueUri);
  const firstReservationId = overdueUri ? idFromUri(overdueUri) : null;
  const othersCount = Math.max(overdueRefundProofCount - 1, 0);

  let body: string;
  if (blockedByAdmin) body = t('navbar.blockedBanner.adminBody');
  else if (waitingForUnblock) body = t('navbar.blockedBanner.bodyWaiting');
  else if (overdueRefundProofCount > 1) {
    body = t('navbar.blockedBanner.bodyMany', { count: overdueRefundProofCount });
  } else body = t('navbar.blockedBanner.body');

  return (
    <div
      className="alert alert-danger border-0 rounded-0 mb-0 d-flex flex-wrap align-items-center gap-2 px-3 pt-3 pb-2 ryden-blocked-banner"
      role="alert"
      aria-live="polite"
    >
      <i className="bi bi-shield-exclamation fs-5 me-1" aria-hidden="true"></i>
      <div className="flex-grow-1">
        <strong className="d-block">{t('navbar.blockedBanner.title')}</strong>
        <span className="small d-block">{body}</span>
        {blockedByAdmin && supportEmail ? (
          <span className="small d-block">
            {t('navbar.blockedBanner.adminContact')}{' '}
            <a href={`mailto:${supportEmail}`} className="alert-link">
              {supportEmail}
            </a>
          </span>
        ) : null}
        {overdue && firstReservationId != null ? (
          <span className="small d-block">
            {t('navbar.blockedBanner.overdueReservation')}{' '}
            <Link
              to={myReservationDetail(firstReservationId, { role: 'OWNER' })}
              className="alert-link"
            >
              {overdue.carName} · {reservationDates(overdue.startDate, overdue.endDate, i18n.language)}
            </Link>
            {othersCount > 0 ? ` ${t('navbar.blockedBanner.andMore', { count: othersCount })}` : null}
          </span>
        ) : null}
      </div>
      {blockedByAdmin || waitingForUnblock ? null : overdueRefundProofCount === 1 && firstReservationId != null ? (
        <Link
          to={myReservationDetail(firstReservationId, { role: 'OWNER' })}
          className="btn btn-light btn-sm fw-semibold border"
        >
          <i className="bi bi-upload me-1" aria-hidden="true"></i>
          {t('navbar.blockedBanner.ctaUploadSingle')}
        </Link>
      ) : (
        <Link to={paths.ownerReservations} className="btn btn-light btn-sm fw-semibold border">
          <i className="bi bi-receipt me-1" aria-hidden="true"></i>
          {t('navbar.blockedBanner.cta')}
        </Link>
      )}
    </div>
  );
}

export interface LogoutConfirmModalProps {
  open: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

/** Asks to confirm the logout. */
export function LogoutConfirmModal({ open, onClose, onConfirm }: LogoutConfirmModalProps) {
  const { t } = useTranslation();

  return (
    <Modal
      id="navbarLogoutModal"
      title={t('navbar.logoutConfirm.title')}
      message={t('navbar.logoutConfirm.message')}
      size="sm"
      open={open}
      onOpenChange={(isOpen) => {
        if (!isOpen) onClose();
      }}
      cancelLabel={t('common.cancel')}
      confirmLabel={t('navbar.logoutConfirm.submit')}
      cancelClass="btn btn-light border rounded-3"
      confirmClass="btn btn-primary rounded-3"
      onCancel={onClose}
      onConfirm={onConfirm}
    />
  );
}
