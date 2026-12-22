import { useTranslation } from 'react-i18next';
import { Link } from 'react-router-dom';
import type { UserDto } from '../../../api/types';
import { paths, myCarDetail } from '../../../routes/paths';
import { BreadcrumbTrail, LoadingBlock } from '../../../components/ryden';
import { idFromUri } from '../api';
import { useCarModel } from '../hooks';
import type { CarDto } from '../types';

// =============================================================================
// (3) Resultado post-publicación: pending (modelo nuevo no validado) o
// confirmación.
// =============================================================================
export default function PublishResult({
  car,
  user,
  newCatalogEntry,
}: {
  car: CarDto;
  user: UserDto | null;
  newCatalogEntry: boolean;
}) {
  const { t } = useTranslation();
  const carId = idFromUri(car.links.self);
  const model = useCarModel(car.links.model);

  if (model.isLoading) {
    return (
      <div className="container py-5">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }

  // Pending: la marca/modelo quedó pendiente de aprobación admin.
  if (model.data?.validated === false) {
    return (
      <div className="container py-5">
        <BreadcrumbTrail currentLabel={t('owner.pending.title')} />
        <div className="row justify-content-center">
          <div className="col-md-9 col-lg-7">
            <div className="card ry-glass-flat rounded-4">
              <div className="card-body p-4 p-md-5 text-center">
                <div className="mb-3">
                  <i className="bi bi-hourglass-split ry-text-warning" style={{ fontSize: '2.5rem' }} aria-hidden="true" />
                </div>
                <h1 className="h3 fw-bold mb-2">{t('owner.pending.title')}</h1>
                <p className="text-secondary mb-4">{t('owner.pending.subtitle')}</p>

                <div className="card mb-4 text-start bg-light">
                  <div className="card-body">
                    <p className="mb-2">
                      <strong>{t('owner.pending.brandLabel')}:</strong> {car.brandName}
                      <span className="badge bg-warning ms-2">{t('owner.pending.pendingNote')}</span>
                    </p>
                    <p className="mb-0">
                      <strong>{t('owner.pending.modelLabel')}:</strong> {car.modelName}
                      <span className="badge bg-warning ms-2">{t('owner.pending.pendingNote')}</span>
                    </p>
                  </div>
                </div>

                <div className="d-grid gap-2 d-sm-flex justify-content-sm-center">
                  {carId && (
                    <Link to={myCarDetail(carId)} className="btn btn-primary">
                      <i className="bi bi-car-front me-1" aria-hidden="true" />
                      {t('owner.pending.viewInMyCars')}
                    </Link>
                  )}
                  <Link to="/" className="btn btn-outline-secondary">{t('owner.pending.backToHome')}</Link>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Confirmación.
  // El backend pone LACK_DOC al publicar sin seguro y ACTIVE con seguro
  // (CarServiceImpl.publish): el status explícito es la única señal necesaria.
  const lackDoc = car.status === 'lack_doc';
  return (
    <div className="container py-5">
      <BreadcrumbTrail currentLabel={t('owner.confirmation.title')} />
      <div className="row justify-content-center">
        <div className="col-md-9 col-lg-7">
          <div className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 p-md-5 text-center">
              <div className="mb-3">
                <i className="bi bi-check-circle-fill text-success" style={{ fontSize: '2.5rem' }} aria-hidden="true" />
              </div>
              <h1 className="h3 fw-bold mb-2">{t('owner.confirmation.title')}</h1>
              {user?.forename && (
                <p className="mb-1">{t('owner.confirmation.greeting', { name: user.forename })}</p>
              )}
              <p className="mb-1">
                {t('owner.confirmation.message', { brand: car.brandName, model: car.modelName })}
              </p>
              <p className="text-secondary mb-4">
                {t(
                  lackDoc
                    ? 'owner.confirmation.subtitleLackDoc'
                    : 'owner.confirmation.subtitle',
                )}
              </p>

              <div className="card mb-4 text-start bg-light">
                <div className="card-body">
                  <p className="mb-2"><strong>{t('owner.confirmation.brand')}</strong> {car.brandName}</p>
                  <p className="mb-2"><strong>{t('owner.confirmation.model')}</strong> {car.modelName}</p>
                  {car.year ? (
                    <p className="mb-2"><strong>{t('owner.confirmation.year')}</strong> {car.year}</p>
                  ) : null}
                  <p className="mb-2"><strong>{t('owner.confirmation.plate')}</strong> {car.plate}</p>
                  <p className="mb-2"><strong>{t('owner.confirmation.type')}</strong> {t(`owner.enums.type.${car.type}`)}</p>
                  <p className="mb-2"><strong>{t('owner.confirmation.powertrain')}</strong> {t(`owner.enums.powertrain.${car.powertrain}`)}</p>
                  <p className="mb-0"><strong>{t('owner.confirmation.transmission')}</strong> {t(`owner.enums.transmission.${car.transmission}`)}</p>
                </div>
              </div>

              {newCatalogEntry && (
                <div className="alert alert-info d-flex align-items-start gap-2 text-start mb-4" role="alert">
                  <i className="bi bi-info-circle-fill flex-shrink-0 mt-1" aria-hidden="true" />
                  <span>
                    {t('owner.confirmation.newCatalogEntry', { brand: car.brandName, model: car.modelName })}
                  </span>
                </div>
              )}

              {lackDoc && (
                <div className="alert alert-warning d-flex align-items-start gap-2 text-start mb-4" role="alert">
                  <i className="bi bi-shield-exclamation flex-shrink-0 mt-1" aria-hidden="true" />
                  <span>{t('owner.confirmation.lackDoc')}</span>
                </div>
              )}

              <div className="d-grid gap-2 d-sm-flex justify-content-sm-center">
                {carId && (
                  <Link to={myCarDetail(carId)} className="btn btn-primary">
                    <i
                      className={`bi ${lackDoc ? 'bi-eye' : 'bi-plus-lg'} me-1`}
                      aria-hidden="true"
                    />
                    {t(
                      lackDoc
                        ? 'owner.confirmation.viewDetailCta'
                        : 'owner.confirmation.addAvailabilityCta',
                    )}
                  </Link>
                )}
                <Link to={paths.myCars} className="btn btn-outline-primary">
                  <i className="bi bi-car-front me-1" aria-hidden="true" />
                  {t('owner.confirmation.myCarsCta')}
                </Link>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
