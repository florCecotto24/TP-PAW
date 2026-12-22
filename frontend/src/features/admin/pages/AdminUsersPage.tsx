import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { collectionQueryPath } from '../../../api/apiDiscovery';
import { MediaTypes } from '../../../api/mediaTypes';
import { pageIndexFromParams, totalPagesOf, withPageIndex } from '../../../api/pageParam';
import type { UserDto } from '../../../api/types';
import { ConfirmModal, EmptyState, LoadingBlock } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { paths } from '../../../routes/paths';
import { useSessionStore } from '../../../session/sessionStore';
import { openAuthenticatedBinary, patchUser, userDocumentPath } from '../api';
import {
  parseAdminUserFilters,
  withAdminUserFilters,
  type AdminBlockedFilter,
  type AdminRoleFilter,
  type AdminUserListFilters,
} from '../adminListFilters';
import AdminPageHeader from '../components/AdminPageHeader';
import AdminPagination from '../components/AdminPagination';
import { idFromSelf } from '../types';
import { useAdminErrorMessage } from '../useAdminErrorMessage';
import { ADMIN_PAGE_SIZE, usePagedList } from '../usePagedList';

const EMPTY_FILTERS: AdminUserListFilters = { q: '', role: '', blocked: '' };

/** A destructive action waiting for the admin's confirmation. */
type UserActionKind = 'block' | 'unblock' | 'promote' | 'demote';
type PendingUserAction = { user: UserDto; kind: UserActionKind };

const ACTION_PATCH: Record<UserActionKind, Record<string, unknown>> = {
  block: { blocked: true },
  unblock: { blocked: false },
  promote: { role: 'admin' },
  demote: { role: 'user' },
};

const CONFIRM_KEY: Record<UserActionKind, string> = {
  block: 'confirmBlock',
  unblock: 'confirmUnblock',
  promote: 'confirmPromote',
  demote: 'confirmDemote',
};

function UserDocRow({
  type,
  uploaded,
  validated,
  busy,
  onView,
  onToggleValidate,
}: {
  type: 'license' | 'identity';
  uploaded?: boolean;
  validated: boolean;
  busy: boolean;
  onView: () => void;
  onToggleValidate: (next: boolean) => void;
}) {
  const { t } = useTranslation();
  const label = t(`admin.users.docs.${type}`);
  let statusLabel = t('admin.users.docs.missing');
  let badgeClass = 'bg-secondary-subtle text-secondary-emphasis';
  if (uploaded && validated) {
    statusLabel = t('admin.users.docs.validated');
    badgeClass = 'text-bg-success';
  } else if (uploaded) {
    statusLabel = t('admin.users.docs.pending');
    badgeClass = 'text-bg-warning';
  }

  return (
    <div className="admin-doc-row">
      <span className="text-secondary">{label}</span>
      <span className={`badge ${badgeClass}`}>{statusLabel}</span>
      {uploaded ? (
        <div className="d-flex gap-2">
          <button
            type="button"
            className="btn btn-link btn-sm p-0"
            disabled={busy}
            onClick={onView}
          >
            {t('admin.users.docs.view')}
          </button>
          <button
            type="button"
            className="btn btn-link btn-sm p-0"
            disabled={busy}
            onClick={() => onToggleValidate(!validated)}
          >
            {validated ? t('admin.users.docs.invalidate') : t('admin.users.docs.validate')}
          </button>
        </div>
      ) : null}
    </div>
  );
}

export default function AdminUsersPage() {
  const { t } = useTranslation();
  const errorMessage = useAdminErrorMessage();
  const currentUser = useSessionStore((s) => s.currentUser);
  const currentUserId = idFromSelf(currentUser?.links);

  const [searchParams, setSearchParams] = useSearchParams();
  // Filtros aplicados viven en la URL (sanitizados); draft es solo el form editable.
  const applied = useMemo(() => parseAdminUserFilters(searchParams), [searchParams]);
  const [draft, setDraft] = useState<AdminUserListFilters>(() => parseAdminUserFilters(searchParams));

  // Resync draft when applied filters change (back/forward), not on every page click.
  const appliedKey = JSON.stringify(applied);
  useEffect(() => {
    setDraft(applied);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [appliedKey]);

  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busySelf, setBusySelf] = useState<string | null>(null);
  const [pending, setPending] = useState<PendingUserAction | null>(null);

  const pageIndex = pageIndexFromParams(searchParams);

  const listPath = useMemo(() => {
    return collectionQueryPath('users', {
      role: applied.role || undefined,
      blocked: applied.blocked || undefined,
      q: applied.q || undefined,
    });
  }, [applied]);

  const list = usePagedList<UserDto>(listPath, MediaTypes.userPrivate, pageIndex + 1, ADMIN_PAGE_SIZE, [applied]);
  useClampedPage({
    pageIndex,
    totalPages: totalPagesOf(list.page.total, ADMIN_PAGE_SIZE),
    ready: !list.loading && !list.error,
  });

  const hasActiveFilters = Boolean(applied.q || applied.role || applied.blocked);

  const runAction = useCallback(
    async (user: UserDto, action: () => Promise<unknown>, successMessage?: string) => {
      setActionError(null);
      setNotice(null);
      setBusySelf(user.links.self);
      try {
        await action();
        if (successMessage) setNotice(successMessage);
        list.reload();
      } catch (err) {
        setActionError(errorMessage(err));
      } finally {
        setBusySelf(null);
      }
    },
    [errorMessage, list],
  );

  const confirmPending = () => {
    if (!pending) return;
    const { user, kind } = pending;
    setPending(null);
    void runAction(
      user,
      () => patchUser(user.links.self, ACTION_PATCH[kind]),
      t(`admin.users.success.${kind}`, { name: `${user.forename} ${user.surname}` }),
    );
  };

  const onSubmitFilters = (e: React.FormEvent) => {
    e.preventDefault();
    const next: AdminUserListFilters = {
      q: draft.q.trim(),
      role: draft.role,
      blocked: draft.blocked,
    };
    setDraft(next);
    // Cambiar filtros vuelve a la primera página (el conteo cambia).
    setSearchParams(withPageIndex(withAdminUserFilters(searchParams, next), 0));
  };

  const onClearFilters = () => {
    setDraft(EMPTY_FILTERS);
    setSearchParams(withPageIndex(withAdminUserFilters(searchParams, EMPTY_FILTERS), 0));
  };

  const onViewDocument = async (user: UserDto, type: 'license' | 'identity') => {
    const ok = await openAuthenticatedBinary(userDocumentPath(user, type));
    if (!ok) setActionError(t('admin.users.docs.openFailed'));
  };

  const displayError = actionError ?? (list.error ? errorMessage(list.error) : null);
  const confirmKey = `admin.users.${CONFIRM_KEY[pending?.kind ?? 'demote']}`;

  return (
    <>
      <AdminPageHeader
        title={t('admin.users.title')}
        subtitle={t('admin.users.subtitle')}
        actions={(
          <Link to={paths.admin.createAdmin} className="btn btn-primary btn-sm">
            <i className="bi bi-person-plus-fill me-1" aria-hidden="true" />
            {t('admin.users.createAdmin')}
          </Link>
        )}
      />

      <form className="row g-2 align-items-end mb-4" onSubmit={onSubmitFilters}>
        <div className="col-md">
          <label className="form-label small mb-1" htmlFor="adminUserSearch">
            {t('admin.users.filter.search')}
          </label>
          <input
            id="adminUserSearch"
            type="search"
            className="form-control form-control-sm"
            placeholder={t('admin.users.filter.searchPlaceholder')}
            value={draft.q}
            onChange={(e) => setDraft((prev) => ({ ...prev, q: e.target.value }))}
            autoComplete="off"
          />
        </div>
        <div className="col-md-3 col-lg-2">
          <label className="form-label small mb-1" htmlFor="adminUserRole">
            {t('admin.users.filter.role')}
          </label>
          <select
            id="adminUserRole"
            className="form-select form-select-sm"
            value={draft.role}
            onChange={(e) => setDraft((prev) => ({ ...prev, role: e.target.value as AdminRoleFilter }))}
          >
            <option value="">{t('admin.users.filter.roleAll')}</option>
            <option value="user">{t('admin.users.roles.user')}</option>
            <option value="admin">{t('admin.users.roles.admin')}</option>
          </select>
        </div>
        <div className="col-md-3 col-lg-2">
          <label className="form-label small mb-1" htmlFor="adminUserBlocked">
            {t('admin.users.filter.status')}
          </label>
          <select
            id="adminUserBlocked"
            className="form-select form-select-sm"
            value={draft.blocked}
            onChange={(e) =>
              setDraft((prev) => ({ ...prev, blocked: e.target.value as AdminBlockedFilter }))
            }
          >
            <option value="">{t('admin.users.filter.statusAll')}</option>
            <option value="false">{t('admin.users.filter.statusActive')}</option>
            <option value="true">{t('admin.users.filter.statusBlocked')}</option>
          </select>
        </div>
        <div className="col-md-auto d-flex gap-2">
          <button type="submit" className="btn btn-primary btn-sm admin-filter-btn">
            {t('admin.users.filter.apply')}
          </button>
          {hasActiveFilters ? (
            <button
              type="button"
              className="btn btn-outline-secondary btn-sm admin-filter-btn"
              onClick={onClearFilters}
            >
              {t('admin.users.filter.clear')}
            </button>
          ) : null}
        </div>
      </form>

      {notice ? <div className="alert alert-success" role="status">{notice}</div> : null}
      {displayError ? <div className="alert alert-danger" role="alert">{displayError}</div> : null}
      {list.loading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!list.loading && list.items.length === 0 ? (
        <EmptyState
          icon="bi-people"
          title={hasActiveFilters ? t('admin.users.emptyFiltered') : t('admin.users.empty')}
          inCard
        />
      ) : null}

      {!list.loading && list.items.length > 0 ? (
        <div className="card ry-glass-flat rounded-4 overflow-hidden">
          <div className="table-responsive">
            <table className="table table-hover align-middle mb-0 admin-table admin-table--users">
              <thead>
                <tr>
                  <th scope="col">{t('admin.users.col.user')}</th>
                  <th scope="col">{t('admin.users.col.role')}</th>
                  <th scope="col">{t('admin.users.col.status')}</th>
                  <th scope="col" className="admin-table__cell--wrap">{t('admin.users.col.docs')}</th>
                  <th scope="col" className="text-end admin-table__cell--wrap">{t('admin.users.col.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {list.items.map((user) => {
                  const userId = idFromSelf(user.links);
                  const isMe = userId === currentUserId;
                  const busy = busySelf === user.links.self;
                  const roleKey = user.role === 'admin' ? 'admin' : 'user';
                  const statusKey = user.blocked ? 'blocked' : 'active';
                  return (
                    <tr key={user.links.self}>
                      <td>
                        <div className="d-flex align-items-center gap-2">
                          <span className="admin-table__main text-truncate" title={`${user.forename} ${user.surname}`}>
                            {user.forename} {user.surname}
                          </span>
                          {isMe ? (
                            <span className="badge bg-secondary-subtle text-secondary-emphasis">{t('admin.users.me')}</span>
                          ) : null}
                        </div>
                        <div className="small text-secondary text-truncate" title={user.email ?? undefined}>
                          {user.email ?? '—'}
                        </div>
                      </td>
                      <td>{t(`admin.users.roles.${roleKey}`)}</td>
                      <td>
                        <span className={`badge ${user.blocked ? 'text-bg-danger' : 'text-bg-success'}`}>
                          {t(`admin.users.statuses.${statusKey}`)}
                        </span>
                      </td>
                      <td className="small admin-table__cell--wrap">
                        <UserDocRow
                          type="license"
                          uploaded={user.licenseUploaded}
                          validated={user.licenseValidated}
                          busy={busy}
                          onView={() => void onViewDocument(user, 'license')}
                          onToggleValidate={(next) =>
                            void runAction(user, () =>
                              patchUser(user.links.self, { licenseValidated: next }),
                            )
                          }
                        />
                        <UserDocRow
                          type="identity"
                          uploaded={user.identityUploaded}
                          validated={user.identityValidated}
                          busy={busy}
                          onView={() => void onViewDocument(user, 'identity')}
                          onToggleValidate={(next) =>
                            void runAction(user, () =>
                              patchUser(user.links.self, { identityValidated: next }),
                            )
                          }
                        />
                      </td>
                      <td className="text-end admin-table__cell--wrap">
                        <div className="d-flex flex-wrap gap-2 justify-content-end">
                          {user.role !== 'admin' && !isMe ? (
                            <button
                              type="button"
                              className="btn btn-outline-primary btn-sm"
                              disabled={busy}
                              onClick={() => setPending({ user, kind: 'promote' })}
                            >
                              {t('admin.users.actions.promote')}
                            </button>
                          ) : null}
                          {user.role === 'admin' && !isMe ? (
                            <button
                              type="button"
                              className="btn btn-outline-warning btn-sm"
                              disabled={busy}
                              onClick={() => setPending({ user, kind: 'demote' })}
                            >
                              {t('admin.users.actions.demote')}
                            </button>
                          ) : null}
                          {!user.blocked && !isMe ? (
                            <button
                              type="button"
                              className="btn btn-outline-danger btn-sm"
                              disabled={busy}
                              onClick={() => setPending({ user, kind: 'block' })}
                            >
                              {t('admin.users.actions.block')}
                            </button>
                          ) : null}
                          {user.blocked ? (
                            <button
                              type="button"
                              className="btn btn-outline-success btn-sm"
                              disabled={busy}
                              onClick={() => setPending({ user, kind: 'unblock' })}
                            >
                              {t('admin.users.actions.unblock')}
                            </button>
                          ) : null}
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

      <AdminPagination total={list.page.total} pageSize={ADMIN_PAGE_SIZE} currentPage={pageIndex} />

      <ConfirmModal
        id="adminUserConfirmModal"
        title={t(`${confirmKey}.title`)}
        message={
          pending
            ? t(`${confirmKey}.message`, {
              name: `${pending.user.forename} ${pending.user.surname}`,
              email: pending.user.email ?? '—',
            })
            : ''
        }
        action="#"
        cancelLabel={t('admin.users.confirmBack')}
        confirmLabel={t(`${confirmKey}.confirm`)}
        variant={pending?.kind === 'block' ? 'danger' : pending?.kind === 'demote' ? 'warning' : 'default'}
        confirmButtonClass={
          pending?.kind === 'block'
            ? 'btn btn-danger'
            : pending?.kind === 'demote'
              ? 'btn btn-warning'
              : 'btn btn-primary'
        }
        open={pending != null}
        onOpenChange={(open) => {
          if (!open) setPending(null);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          confirmPending();
        }}
      />
    </>
  );
}
