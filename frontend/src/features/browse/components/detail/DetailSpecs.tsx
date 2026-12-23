import { useTranslation } from 'react-i18next';
import { SpecCard } from '../../../../components/ryden';
import type { CarDto } from '../../types';

export default function DetailSpecs({ car }: { car: CarDto }) {
  const { t } = useTranslation();

  return (
    <section className="ry-detail-panel ry-glass-flat" aria-labelledby="detail-specs-title">
      <h2 className="ry-detail-panel__title" id="detail-specs-title">
        {t('carDetail.specification')}
      </h2>
      <ul className="ry-spec-list">
        {car.type ? (
          <SpecCard icon="bi-car-front" label={t('browse.detail.spec.type')} value={t(`browse.carType.${car.type}`)} />
        ) : null}
        <SpecCard
          icon="bi-gear-wide-connected"
          label={t('browse.detail.spec.transmission')}
          value={t(`browse.transmission.${car.transmission}`)}
        />
        <SpecCard
          icon="bi-fuel-pump"
          label={t('browse.detail.spec.fuel')}
          value={t(`browse.powertrain.${car.powertrain}`)}
        />
        {car.year != null ? (
          <SpecCard icon="bi-calendar3" label={t('browse.detail.spec.year')} value={String(car.year)} />
        ) : null}
        <SpecCard
          icon="bi-calendar-check"
          label={t('browse.detail.spec.minRental')}
          value={t('browse.detail.spec.minRentalDays', { count: car.minimumRentalDays })}
        />
        <SpecCard
          icon="bi-shield-check"
          label={t('browse.detail.spec.insurance')}
          value={
            car.hasInsurance
              ? t('browse.detail.spec.insuranceUploaded')
              : t('browse.detail.spec.insuranceMissing')
          }
        />
      </ul>
    </section>
  );
}
