import { useTranslation } from 'react-i18next';
import { Avatar, ChatAttachmentPreview, TextPlaceholder } from '../../../components/ryden';
import { formatDateTime } from '../../../i18n/dateFormat';
import { useUserBrief } from '../../browse/hooks';
import { messageSender } from '../messageSender';
import type { MessageDto } from '../types';

/** A message of the chat of a reservation as the admin reads it, with its sender read from `links.sender`. */
export default function AdminChatMessage({ message }: { message: MessageDto }) {
  const { t, i18n } = useTranslation();
  const senderQuery = useUserBrief(message.links.sender);
  const sender = messageSender(
    senderQuery.data,
    t('admin.reservationChat.deletedUser'),
    t('admin.reservationChat.unknownSender'),
  );
  const bodyText = (message.body ?? '').trim();
  const attachmentUri = message.hasAttachment ? message.links.attachment : undefined;

  return (
    <li className="list-group-item bg-transparent">
      <div className="d-flex gap-3">
        <Avatar
          forename={sender.forename}
          surname={sender.surname}
          className="reviewer-avatar flex-shrink-0"
          imgClassName="reviewer-avatar flex-shrink-0"
          colored
          barePhoto
        />
        <div className="flex-grow-1 reservation-chat-admin__body">
          <div className="d-flex flex-wrap justify-content-between gap-2 mb-1">
            <span className="fw-semibold">{senderQuery.isLoading ? <TextPlaceholder /> : sender.name}</span>
            <time className="text-secondary small" dateTime={message.createdAt}>
              {formatDateTime(message.createdAt, i18n.language)}
            </time>
          </div>
          {attachmentUri ? (
            <div className="mb-2">
              <ChatAttachmentPreview
                attachmentUri={attachmentUri}
                attachmentMeta={message.attachment ?? undefined}
              />
            </div>
          ) : null}
          {bodyText ? <p className="mb-0 text-break">{bodyText}</p> : null}
        </div>
      </div>
    </li>
  );
}
