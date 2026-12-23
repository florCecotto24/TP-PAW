import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { collectionQueryPath } from '../../../api/apiDiscovery';
import { MediaTypes } from '../../../api/mediaTypes';
import { pageIndexFromParams, withPageIndex } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';
import type { UserDto } from '../../../api/types';
import { ConfirmModal, EmptyState, LoadingBlock } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { paths } from '../../../routes/paths';
import { useSessionStore } from '../../../session/sessionStore';
import { openAuthenticatedBinary, patchUser, userDocumentPath } from '../api';
import {
  parseAdminUserFilters,
  withAdminUserFilters,
  type AdminUserListFilters,
} from '../adminListFilters';
import AdminPageHeader from '../components/AdminPageHeader';
import AdminPagination from '../components/AdminPagination';
import AdminUsersFilterForm from '../components/AdminUsersFilterForm';
import AdminUsersTable from '../components/AdminUsersTable';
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

export default function AdminUsersPage() {
  const { t } = useTranslation();
  const errorMessage = useAdminErrorMessage();
  const currentUser = useSessionStore((s) => s.currentUser);

  const [searchParams, setSearchParams] = useSearchParams();
  const applied = useMemo(() => parseAdminUserFilters(searchParams), [searchParams]);
  const [draft, setDraft] = useState<AdminUserListFilters>(() => parseAdminUserFilters(searchParams));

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

  const list = usePagedList<UserDto>(listPath, MediaTypes.userPrivateList, pageIndex + 1, undefined, [applied]);
  const effectivePageSize = pageSizeFromLinks(list.page, ADMIN_PAGE_SIZE);
  useClampedPage({
    pageIndex,
    totalPages: totalPagesFromLinks(list.page, effectivePageSize),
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

      <AdminUsersFilterForm
        draft={draft}
        hasActiveFilters={hasActiveFilters}
        onDraftChange={setDraft}
        onSubmit={onSubmitFilters}
        onClear={onClearFilters}
      />

      {notice ? <div className="alert alert-success" role="status">{notice}</div> : null}
      {displayError ? <div className="alert alert-danger" role="alert">{displayError}</div> : null}
      {list.loading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!list.loading && !list.error && list.items.length === 0 ? (
        <EmptyState
          icon="bi-people"
          title={hasActiveFilters ? t('admin.users.emptyFiltered') : t('admin.users.empty')}
          inCard
        />
      ) : null}

      {!list.loading && list.items.length > 0 ? (
        <AdminUsersTable
          users={list.items}
          currentUserSelf={currentUser?.links?.self}
          busySelf={busySelf}
          onViewDocument={(user, type) => void onViewDocument(user, type)}
          onToggleDocumentValidation={(user, type, next) =>
            void runAction(user, () =>
              patchUser(
                user.links.self,
                type === 'license' ? { licenseValidated: next } : { identityValidated: next },
              ),
            )
          }
          onRequestPromote={(user) => setPending({ user, kind: 'promote' })}
          onRequestDemote={(user) => setPending({ user, kind: 'demote' })}
          onRequestBlock={(user) => setPending({ user, kind: 'block' })}
          onRequestUnblock={(user) => setPending({ user, kind: 'unblock' })}
        />
      ) : null}

      <AdminPagination total={list.page.total} pageSize={effectivePageSize} currentPage={pageIndex} />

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
