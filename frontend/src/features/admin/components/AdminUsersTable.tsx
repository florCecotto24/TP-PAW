import { useTranslation } from 'react-i18next';
import type { UserDto } from '../../../api/types';
import { sameResource } from '../../../api/uri';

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

export interface AdminUsersTableProps {
  users: UserDto[];
  currentUserSelf: string | undefined;
  busySelf: string | null;
  onViewDocument: (user: UserDto, type: 'license' | 'identity') => void;
  onToggleDocumentValidation: (user: UserDto, type: 'license' | 'identity', next: boolean) => void;
  onRequestPromote: (user: UserDto) => void;
  onRequestDemote: (user: UserDto) => void;
  onRequestBlock: (user: UserDto) => void;
  onRequestUnblock: (user: UserDto) => void;
}

export default function AdminUsersTable({
  users,
  currentUserSelf,
  busySelf,
  onViewDocument,
  onToggleDocumentValidation,
  onRequestPromote,
  onRequestDemote,
  onRequestBlock,
  onRequestUnblock,
}: AdminUsersTableProps) {
  const { t } = useTranslation();

  return (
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
            {users.map((user) => {
              const isMe = sameResource(user.links.self, currentUserSelf);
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
                      onView={() => onViewDocument(user, 'license')}
                      onToggleValidate={(next) => onToggleDocumentValidation(user, 'license', next)}
                    />
                    <UserDocRow
                      type="identity"
                      uploaded={user.identityUploaded}
                      validated={user.identityValidated}
                      busy={busy}
                      onView={() => onViewDocument(user, 'identity')}
                      onToggleValidate={(next) => onToggleDocumentValidation(user, 'identity', next)}
                    />
                  </td>
                  <td className="text-end admin-table__cell--wrap">
                    <div className="d-flex flex-wrap gap-2 justify-content-end">
                      {user.role !== 'admin' && !isMe ? (
                        <button
                          type="button"
                          className="btn btn-outline-primary btn-sm"
                          disabled={busy}
                          onClick={() => onRequestPromote(user)}
                        >
                          {t('admin.users.actions.promote')}
                        </button>
                      ) : null}
                      {user.role === 'admin' && !isMe ? (
                        <button
                          type="button"
                          className="btn btn-outline-warning btn-sm"
                          disabled={busy}
                          onClick={() => onRequestDemote(user)}
                        >
                          {t('admin.users.actions.demote')}
                        </button>
                      ) : null}
                      {!user.blocked && !isMe ? (
                        <button
                          type="button"
                          className="btn btn-outline-danger btn-sm"
                          disabled={busy}
                          onClick={() => onRequestBlock(user)}
                        >
                          {t('admin.users.actions.block')}
                        </button>
                      ) : null}
                      {user.blocked && !isMe ? (
                        <button
                          type="button"
                          className="btn btn-outline-success btn-sm"
                          disabled={busy}
                          onClick={() => onRequestUnblock(user)}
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
  );
}
