import type { FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import type {
  AdminBlockedFilter,
  AdminRoleFilter,
  AdminUserListFilters,
} from '../adminListFilters';

export interface AdminUsersFilterFormProps {
  draft: AdminUserListFilters;
  hasActiveFilters: boolean;
  onDraftChange: (updater: (prev: AdminUserListFilters) => AdminUserListFilters) => void;
  onSubmit: (e: FormEvent) => void;
  onClear: () => void;
}

export default function AdminUsersFilterForm({
  draft,
  hasActiveFilters,
  onDraftChange,
  onSubmit,
  onClear,
}: AdminUsersFilterFormProps) {
  const { t } = useTranslation();

  return (
    <form className="row g-2 align-items-end mb-3" onSubmit={onSubmit}>
      <div className="col-md-4">
        <label className="form-label small mb-1" htmlFor="adminUserSearch">
          {t('admin.users.filter.search')}
        </label>
        <input
          id="adminUserSearch"
          type="search"
          className="form-control form-control-sm"
          placeholder={t('admin.users.filter.searchPlaceholder')}
          value={draft.q}
          onChange={(e) => onDraftChange((prev) => ({ ...prev, q: e.target.value }))}
          autoComplete="off"
        />
      </div>
      <div className="col-md-3">
        <label className="form-label small mb-1" htmlFor="adminUserRole">
          {t('admin.users.filter.role')}
        </label>
        <select
          id="adminUserRole"
          className="form-select form-select-sm"
          value={draft.role}
          onChange={(e) => onDraftChange((prev) => ({ ...prev, role: e.target.value as AdminRoleFilter }))}
        >
          <option value="">{t('admin.users.filter.roleAll')}</option>
          <option value="user">{t('admin.users.roles.user')}</option>
          <option value="admin">{t('admin.users.roles.admin')}</option>
        </select>
      </div>
      <div className="col-md-2">
        <label className="form-label small mb-1" htmlFor="adminUserBlocked">
          {t('admin.users.filter.status')}
        </label>
        <select
          id="adminUserBlocked"
          className="form-select form-select-sm"
          value={draft.blocked}
          onChange={(e) =>
            onDraftChange((prev) => ({ ...prev, blocked: e.target.value as AdminBlockedFilter }))
          }
        >
          <option value="">{t('admin.users.filter.statusAll')}</option>
          <option value="false">{t('admin.users.filter.statusActive')}</option>
          <option value="true">{t('admin.users.filter.statusBlocked')}</option>
        </select>
      </div>
      <div className="col-md-3 d-flex gap-2">
        <button type="submit" className="btn btn-primary btn-sm flex-grow-1">
          {t('admin.users.filter.search')}
        </button>
        {hasActiveFilters ? (
          <button
            type="button"
            className="btn btn-outline-secondary btn-sm flex-grow-1"
            onClick={onClear}
          >
            {t('admin.users.filter.clear')}
          </button>
        ) : null}
      </div>
    </form>
  );
}
