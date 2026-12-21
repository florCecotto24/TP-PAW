import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ConfirmModal } from '../../../../components/ryden';
import { ApiError } from '../../../../api/client';
import { apiErrorMessage } from '../../../../api/apiErrorMessage';
import { useAdminSetCarStatus } from '../../hooks';
import type { CarDto } from '../../types';

export interface DetailAdminActionsProps {
  car: CarDto;
  vehicleLabel: string;
  ownerLoaded: boolean;
  ownerIsAdmin: boolean;
}

/** An admin pauses or resumes the listing from its detail. */
export default function DetailAdminActions({
  car,
  vehicleLabel,
  ownerLoaded,
  ownerIsAdmin,
}: DetailAdminActionsProps) {
  const { t } = useTranslation();
  const adminSetCarStatus = useAdminSetCarStatus();
  const [confirmPauseOpen, setConfirmPauseOpen] = useState(false);

  return (
    <section className="ry-detail-panel ry-detail-panel--compact ry-glass-flat" aria-labelledby="detail-admin-title">
      <h2 className="ry-detail-panel__subtitle" id="detail-admin-title">
        {t('carDetail.admin.sectionTitle')}
      </h2>
      {ownerIsAdmin ? (
        <p className="small text-secondary mb-0">{t('carDetail.admin.ownerIsAdmin')}</p>
      ) : (
        <>
          {adminSetCarStatus.isSuccess ? (
            <div className="alert alert-success py-2 small mb-0">
              {adminSetCarStatus.variables?.status === 'active'
                ? t('carDetail.admin.resumedSuccess')
                : t('carDetail.admin.pausedSuccess')}
            </div>
          ) : null}
          {adminSetCarStatus.isError ? (
            <div className="alert alert-danger py-2 small mb-0">
              {adminSetCarStatus.error instanceof ApiError || adminSetCarStatus.error instanceof Error
                ? apiErrorMessage(t, adminSetCarStatus.error)
                : t('carDetail.admin.error')}
            </div>
          ) : null}
          {car.status === 'active' || car.status === 'paused' ? (
            <button
              type="button"
              className="btn btn-warning btn-sm w-100"
              disabled={adminSetCarStatus.isPending || !ownerLoaded}
              onClick={() => setConfirmPauseOpen(true)}
            >
              {t('carDetail.admin.pause')}
            </button>
          ) : null}
          {car.status === 'admin_paused' ? (
            <button
              type="button"
              className="btn btn-success btn-sm w-100"
              disabled={adminSetCarStatus.isPending}
              onClick={() => adminSetCarStatus.mutate({ carSelfLink: car.links.self, status: 'active' })}
            >
              {t('carDetail.admin.resume')}
            </button>
          ) : null}
        </>
      )}

      <ConfirmModal
        id="carDetailAdminPauseModal"
        title={t('admin.cars.pauseModal.title')}
        // The plate is only exposed to the owner, so the admin sees the car named by its title.
        message={t('admin.cars.pauseModal.message', { plate: car.plate ?? vehicleLabel })}
        action="#"
        cancelLabel={t('admin.cars.pauseModal.back')}
        confirmLabel={t('admin.cars.pauseModal.confirm')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        open={confirmPauseOpen}
        onOpenChange={setConfirmPauseOpen}
        onSubmit={(e) => {
          e.preventDefault();
          setConfirmPauseOpen(false);
          adminSetCarStatus.mutate({ carSelfLink: car.links.self, status: 'admin_paused' });
        }}
      />
    </section>
  );
}
