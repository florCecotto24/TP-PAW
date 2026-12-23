import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { collectionQueryPath } from '../../../api/apiDiscovery';
import { MediaTypes } from '../../../api/mediaTypes';
import { pageIndexFromParams } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';
import { ConfirmModal, EmptyState, LoadingBlock } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { approveBrand, approveModel, rejectBrand, rejectModel } from '../api';
import AdminPageHeader from '../components/AdminPageHeader';
import AdminPagination from '../components/AdminPagination';
import type { BrandDto } from '../types';
import { useAdminErrorMessage } from '../useAdminErrorMessage';
import { ADMIN_PAGE_SIZE, usePagedList } from '../usePagedList';
import { usePendingModels } from '../usePendingModels';

const MODELS_PAGE_PARAM = 'modelsPage';

/** A rejection waiting for the admin's confirmation. */
type PendingReject = { kind: 'brand' | 'model'; link: string; name: string };

export default function AdminCatalogPage() {
  const { t } = useTranslation();
  const errorMessage = useAdminErrorMessage();

  // Each list's page lives in the URL (?page=N and ?modelsPage=N, 0-based).
  const [searchParams] = useSearchParams();
  const pageIndex = pageIndexFromParams(searchParams);
  const modelPageIndex = pageIndexFromParams(searchParams, MODELS_PAGE_PARAM);

  const brands = usePagedList<BrandDto>(
    collectionQueryPath('brands', { validated: 'false' }),
    MediaTypes.brandList,
    pageIndex + 1,
  );
  const models = usePendingModels(modelPageIndex + 1);
  const brandsPageSize = pageSizeFromLinks(brands.page, ADMIN_PAGE_SIZE);
  const modelsPageSize = pageSizeFromLinks(models.page, ADMIN_PAGE_SIZE);
  useClampedPage({
    pageIndex,
    totalPages: totalPagesFromLinks(brands.page, brandsPageSize),
    ready: !brands.loading && !brands.error,
  });
  useClampedPage({
    pageIndex: modelPageIndex,
    totalPages: totalPagesFromLinks(models.page, modelsPageSize),
    ready: !models.loading && !models.error,
    pageParam: MODELS_PAGE_PARAM,
  });
  const [busyLink, setBusyLink] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [pendingReject, setPendingReject] = useState<PendingReject | null>(null);

  /** Approving or rejecting either one can change both lists (a model's brand, a brand's models). */
  const runAction = async (link: string, action: () => Promise<unknown>, successMessage: string) => {
    setActionError(null);
    setActionSuccess(null);
    setBusyLink(link);
    try {
      await action();
      setActionSuccess(successMessage);
      brands.reload();
      models.reload();
    } catch (err) {
      setActionError(errorMessage(err));
    } finally {
      setBusyLink(null);
    }
  };

  const confirmReject = () => {
    if (!pendingReject) return;
    const { kind, link, name } = pendingReject;
    setPendingReject(null);
    void runAction(
      link,
      () => (kind === 'brand' ? rejectBrand(link) : rejectModel(link)),
      t('admin.catalog.rejected', { name }),
    );
  };

  const rejectKey = `admin.catalog.${pendingReject?.kind === 'model' ? 'confirmRejectModel' : 'confirmRejectBrand'}`;
  const displayError =
    actionError
    ?? (brands.error ? errorMessage(brands.error) : null)
    ?? (models.error ? errorMessage(models.error) : null);

  return (
    <>
      <AdminPageHeader title={t('admin.catalog.title')} subtitle={t('admin.catalog.subtitle')} />

      {displayError ? <div className="alert alert-danger" role="alert">{displayError}</div> : null}
      <div role="status">
        {actionSuccess && !displayError ? <div className="alert alert-success">{actionSuccess}</div> : null}
      </div>

      <section className="mb-5">
        <h2 className="h5 fw-semibold mb-3">{t('admin.catalog.pendingBrandsTitle')}</h2>
        {brands.loading ? <LoadingBlock variant="inline" className="mb-3" /> : null}
        {!brands.loading && !brands.error && brands.items.length === 0 ? (
          <EmptyState icon="bi-tags" title={t('admin.catalog.empty')} inCard />
        ) : null}
        {!brands.loading && brands.items.length > 0 ? (
          <div className="card ry-glass-flat rounded-4 overflow-hidden">
            <div className="table-responsive">
              <table className="table table-hover align-middle mb-0 admin-table admin-table--brands">
                <thead>
                  <tr>
                    <th scope="col">{t('admin.catalog.brand')}</th>
                    <th scope="col" className="text-end admin-table__cell--wrap">{t('admin.users.col.actions')}</th>
                  </tr>
                </thead>
                <tbody>
                  {brands.items.map((brand) => {
                    const busy = busyLink === brand.links.self;
                    return (
                      <tr key={brand.links.self}>
                        <td className="admin-table__main" title={brand.name}>{brand.name}</td>
                        <td className="text-end admin-table__cell--wrap">
                          <div className="d-flex flex-wrap gap-2 justify-content-end">
                            <button
                              type="button"
                              className="btn btn-success btn-sm"
                              disabled={busy}
                              onClick={() =>
                                void runAction(
                                  brand.links.self,
                                  () => approveBrand(brand.links.self),
                                  t('admin.catalog.approved', { name: brand.name }),
                                )
                              }
                            >
                              {t('admin.catalog.actions.approveBrand')}
                            </button>
                            <button
                              type="button"
                              className="btn btn-outline-danger btn-sm"
                              disabled={busy}
                              onClick={() => setPendingReject({ kind: 'brand', link: brand.links.self, name: brand.name })}
                            >
                              {t('admin.catalog.actions.rejectBrand')}
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}
        <AdminPagination total={brands.page.total} pageSize={brandsPageSize} currentPage={pageIndex} />
      </section>

      <section>
        <h2 className="h5 fw-semibold mb-3">{t('admin.catalog.pendingModelsTitle')}</h2>
        {models.loading ? <LoadingBlock variant="inline" className="mb-3" /> : null}
        {!models.loading && !models.error && models.items.length === 0 ? (
          <EmptyState icon="bi-list-ul" title={t('admin.catalog.emptyModels')} inCard />
        ) : null}
        {!models.loading && models.items.length > 0 ? (
          <div className="card ry-glass-flat rounded-4 overflow-hidden">
            <div className="table-responsive">
              <table className="table table-hover align-middle mb-0 admin-table admin-table--catalog">
                <thead>
                  <tr>
                    <th scope="col">{t('admin.catalog.col.model')}</th>
                    <th scope="col">{t('admin.catalog.brand')}</th>
                    <th scope="col">{t('admin.catalog.col.type')}</th>
                    <th scope="col" className="text-end admin-table__cell--wrap">{t('admin.users.col.actions')}</th>
                  </tr>
                </thead>
                <tbody>
                  {models.items.map((model) => {
                    const busy = busyLink === model.links.self;
                    const typeLabel = model.type ? t(`admin.cars.types.${model.type}`) : '—';
                    return (
                      <tr key={model.links.self}>
                        <td className="admin-table__main" title={model.name}>{model.name}</td>
                        <td title={model.brandName}>{model.brandName ?? '—'}</td>
                        <td>{typeLabel}</td>
                        <td className="text-end admin-table__cell--wrap">
                          <div className="d-flex flex-wrap gap-2 justify-content-end">
                            <button
                              type="button"
                              className="btn btn-success btn-sm"
                              disabled={busy}
                              onClick={() =>
                                void runAction(
                                  model.links.self,
                                  () => approveModel(model.links.self),
                                  t('admin.catalog.approved', { name: model.name }),
                                )
                              }
                            >
                              {t('admin.catalog.actions.approveModel')}
                            </button>
                            <button
                              type="button"
                              className="btn btn-outline-danger btn-sm"
                              disabled={busy}
                              onClick={() =>
                                setPendingReject({ kind: 'model', link: model.links.self, name: model.name })
                              }
                            >
                              {t('admin.catalog.actions.rejectModel')}
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}
        <AdminPagination
          total={models.page.total}
          pageSize={modelsPageSize}
          currentPage={modelPageIndex}
          pageParam={MODELS_PAGE_PARAM}
          totalKey="admin.catalog.brandsWithPendingModels"
        />
      </section>

      <ConfirmModal
        id="adminCatalogRejectModal"
        title={t(`${rejectKey}.title`)}
        message={
          pendingReject
            ? t(`${rejectKey}.message`, {
              name: pendingReject.name,
            })
            : ''
        }
        action="#"
        cancelLabel={t('admin.catalog.confirmBack')}
        confirmLabel={t(`${rejectKey}.confirm`)}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        open={pendingReject != null}
        onOpenChange={(open) => {
          if (!open) setPendingReject(null);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          confirmReject();
        }}
      />
    </>
  );
}
