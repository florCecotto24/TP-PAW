import { useTranslation } from 'react-i18next';
import { ApiError } from '../../../api/client';
import { apiErrorMessage } from '../../auth/errorMessage';
import type { CarDto } from '../types';

export interface CarDetailAdminCardProps {
  car: CarDto;
  ownerIsAdmin: boolean;
  ownerLoaded: boolean;
  isPending: boolean;
  isSuccess: boolean;
  isError: boolean;
  error: unknown;
  lastStatus: 'active' | 'admin_paused' | undefined;
  onRequestPause: () => void;
  onResume: () => void;
}

export default function CarDetailAdminCard({
  car,
  ownerIsAdmin,
  ownerLoaded,
  isPending,
  isSuccess,
  isError,
  error,
  lastStatus,
  onRequestPause,
  onResume,
}: CarDetailAdminCardProps) {
  const { t } = useTranslation();

  return (
    <div className="card bg-white border-0 shadow-sm rounded-4 mb-3 p-3">
      <h6 className="fw-semibold mb-2">{t('carDetail.admin.sectionTitle')}</h6>
      {ownerIsAdmin ? (
        <p className="small text-secondary mb-0">{t('carDetail.admin.ownerIsAdmin')}</p>
      ) : (
        <>
          {isSuccess ? (
            <div className="alert alert-success py-2 small mb-2">
              {lastStatus === 'active'
                ? t('carDetail.admin.resumedSuccess')
                : t('carDetail.admin.pausedSuccess')}
            </div>
          ) : null}
          {isError ? (
            <div className="alert alert-danger py-2 small mb-2">
              {error instanceof ApiError || error instanceof Error
                ? apiErrorMessage(t, error)
                : t('carDetail.admin.error')}
            </div>
          ) : null}
          {car.status === 'active' || car.status === 'paused' ? (
            <button
              type="button"
              className="btn btn-warning btn-sm rounded-3 w-100"
              disabled={isPending || !ownerLoaded}
              onClick={onRequestPause}
            >
              {t('carDetail.admin.pause')}
            </button>
          ) : null}
          {car.status === 'admin_paused' ? (
            <button
              type="button"
              className="btn btn-success btn-sm rounded-3 w-100"
              disabled={isPending}
              onClick={onResume}
            >
              {t('carDetail.admin.resume')}
            </button>
          ) : null}
        </>
      )}
    </div>
  );
}
