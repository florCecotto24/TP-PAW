import { Alert } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router-dom';
import type { OwnerCarDetailLocationState } from '../../../routes/navigationState';
import { carName } from '../../../i18n/carName';
import type { CarDto } from '../types';

/** What publishing left of the car, for who arrives at its page from the publish form. */
export default function PublishedNotice({ car, modelPending }: { car: CarDto; modelPending: boolean }) {
  const { t } = useTranslation();
  const published = (useLocation().state as OwnerCarDetailLocationState | null)?.published;

  if (!published || !car.links.model) return null;

  const lacksInsurance = car.status === 'lack_doc' && !car.hasInsurance;

  return (
    <Alert variant={modelPending || lacksInsurance ? 'warning' : 'success'} role="status">
      <p className="fw-semibold mb-1">{t(modelPending ? 'owner.published.pendingTitle' : 'owner.published.title')}</p>
      <p className="mb-0">{t('owner.published.message', { car: carName(car, t) })}</p>
      {modelPending ? <p className="mt-1 mb-0">{t('owner.published.pending')}</p> : null}
      {lacksInsurance ? <p className="mt-1 mb-0">{t('owner.published.lackDoc')}</p> : null}
      {!modelPending && car.status === 'active' ? <p className="mt-1 mb-0">{t('owner.published.ready')}</p> : null}
    </Alert>
  );
}
