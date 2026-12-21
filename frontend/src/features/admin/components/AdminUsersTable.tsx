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
  let badgeClass = 'text-bg-secondary';
  if (uploaded && validated) {
    statusLabel = t('admin.users.docs.validated');
    badgeClass = 'text-bg-success';
  } else if (uploaded) {
    statusLabel = t('admin.users.docs.pending');
    badgeClass = 'text-bg-warning';
  }

  return (
    <div className="d-flex flex-wrap align-items-center gap-1 mb-1">
      <span className="small text-secondary">{label}:</span>
      <span className={`badge ${badgeClass}`}>{statusLabel}</span>
      {uploaded ? (
        <>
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
        </>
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
  onPromote: (user: UserDto) => void;
  onRequestDemote: (user: UserDto) => void;
  onRequestBlock: (user: UserDto) => void;
  onUnblock: (user: UserDto) => void;
}

export default function AdminUsersTable({
  users,
  currentUserSelf,
  busySelf,
  onViewDocument,
  onToggleDocumentValidation,
  onPromote,
  onRequestDemote,
  onRequestBlock,
  onUnblock,
}: AdminUsersTableProps) {
  const { t } = useTranslation();

  return (
    <div className="card border-0 shadow-sm bg-white overflow-hidden">
      <div className="table-responsive">
        <table className="table table-hover align-middle mb-0 admin-table admin-table--users">
          <thead className="table-light">
            <tr>
              <th scope="col">{t('admin.users.col.name')}</th>
              <th scope="col">{t('admin.users.col.email')}</th>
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
                    {user.forename} {user.surname}
                    {isMe ? (
                      <span className="badge text-bg-secondary ms-2">{t('admin.users.me')}</span>
                    ) : null}
                  </td>
                  <td>{user.email ?? '—'}</td>
                  <td>{t(`admin.users.roles.${roleKey}`)}</td>
                  <td>{t(`admin.users.statuses.${statusKey}`)}</td>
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
                    <div className="d-flex flex-wrap gap-1 justify-content-end">
                      {user.role !== 'admin' && !isMe ? (
                        <button
                          type="button"
                          className="btn btn-outline-primary btn-sm"
                          disabled={busy}
                          onClick={() => onPromote(user)}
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
                      {user.blocked ? (
                        <button
                          type="button"
                          className="btn btn-outline-success btn-sm"
                          disabled={busy}
                          onClick={() => onUnblock(user)}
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
