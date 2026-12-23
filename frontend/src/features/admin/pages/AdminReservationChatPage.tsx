import { useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useQuery } from '@tanstack/react-query';
import { MediaTypes } from '../../../api/mediaTypes';
import { pageIndexFromParams } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';
import { EmptyState, LoadingBlock } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import AdminChatMessage from '../components/AdminChatMessage';
import AdminPageHeader from '../components/AdminPageHeader';
import { paths } from '../../../routes/paths';
import type { AdminReservationChatLocationState } from '../../../routes/navigationState';
import { resolveResourceUri } from '../../../api/resourceUri';
import { getReservation } from '../../reservations/api';
import AdminPagination from '../components/AdminPagination';
import type { MessageDto } from '../types';
import { useAdminErrorMessage } from '../useAdminErrorMessage';
import { ADMIN_CHAT_PAGE_SIZE, usePagedList } from '../usePagedList';

export default function AdminReservationChatPage() {
  const { t } = useTranslation();
  const { id } = useParams<{ id: string }>();
  const location = useLocation();
  const messagesLinkFromNav = (location.state as AdminReservationChatLocationState | null)?.messagesLink;
  const reservationSelfFromNav = (location.state as AdminReservationChatLocationState | null)?.reservationSelf;
  const [searchParams] = useSearchParams();
  const errorMessage = useAdminErrorMessage();

  const reservationSelf = resolveResourceUri({
    stateUri: reservationSelfFromNav,
    querySelf: searchParams.get('self'),
    routeId: id,
    collection: 'reservations',
  });

  const messagesLinkQuery = useQuery({
    queryKey: ['admin', 'reservation-chat', 'messages-link', messagesLinkFromNav, reservationSelf],
    queryFn: async () => {
      if (messagesLinkFromNav) return messagesLinkFromNav;
      if (!reservationSelf) return null;
      const res = await getReservation(reservationSelf);
      const link = res.data?.links?.messages;
      if (!link) throw new Error('missing messages link');
      return link;
    },
    enabled: Boolean(messagesLinkFromNav || reservationSelf),
  });

  const messagesPath = messagesLinkQuery.data ?? '';

  // The page of the chat lives in the URL (0-based). After a refresh the messages come from the links of the reservation.
  const pageIndex = pageIndexFromParams(searchParams);

  const list = usePagedList<MessageDto>(messagesPath, MediaTypes.messageList, pageIndex + 1, undefined, [
    messagesPath,
  ]);
  const effectivePageSize = pageSizeFromLinks(list.page, ADMIN_CHAT_PAGE_SIZE);
  useClampedPage({
    pageIndex,
    totalPages: totalPagesFromLinks(list.page, effectivePageSize),
    ready: Boolean(messagesPath) && !list.loading && !list.error,
  });

  const displayError = list.error ? errorMessage(list.error) : null;

  const resolvingMessages = messagesLinkQuery.isLoading;
  const messagesResolveFailed = messagesLinkQuery.isError;

  if (!id) {
    return <p className="text-secondary">{t('error.generic')}</p>;
  }

  if (messagesResolveFailed && !resolvingMessages) {
    return (
      <>
        <AdminPageHeader
          title={t('admin.reservationChat.title')}
          midLabel={t('admin.reservations.title')}
          midHref={paths.admin.reservations}
        />
        <div className="alert alert-warning" role="alert">
          {t('admin.reservationChat.openFromList')}
        </div>
      </>
    );
  }

  return (
    <>
      <AdminPageHeader
        title={t('admin.reservationChat.title')}
        midLabel={t('admin.reservations.title')}
        midHref={paths.admin.reservations}
      />
      {displayError ? <div className="alert alert-danger" role="alert">{displayError}</div> : null}
      {resolvingMessages || list.loading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!resolvingMessages && !list.loading && !list.error && list.items.length === 0 ? (
        <EmptyState icon="bi-chat-dots" title={t('admin.reservationChat.noMessages')} inCard />
      ) : null}

      {!resolvingMessages && !list.loading && list.items.length > 0 ? (
        <div className="card ry-glass-flat rounded-4 overflow-hidden">
          <ul className="list-group list-group-flush">
            {list.items.map((message) => (
              <AdminChatMessage key={message.links.self} message={message} />
            ))}
          </ul>
        </div>
      ) : null}

      <AdminPagination total={list.page.total} pageSize={effectivePageSize} currentPage={pageIndex} />
    </>
  );
}
