import {
  Fragment,
  useCallback,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from 'react';
import { useTranslation } from 'react-i18next';
import { useQuery } from '@tanstack/react-query';
import { sameResource } from '../../../api/uri';
import { ApiError } from '../../../api/client';
import { MediaTypes } from '../../../api/mediaTypes';
import { formatTime } from '../../../i18n/dateFormat';
import { sessionClient } from '../../../session/sessionStore';
import { useClientConfig } from '../../../api/clientConfig';
import { apiErrorMessage } from '../../../api/apiErrorMessage';
import {
  idFromUri,
  lastUnseenReceived,
  listMessagesLatestPage,
  markMessageSeen,
  pollMessagesAfter,
} from '../api';
import {
  CHAT_FILE_ACCEPT,
  chatLimits,
  formatFileSize,
  validateChatFile,
} from '../chatAttachment';
import {
  awaitsSeenReceipt,
  formatDayLabel,
  groupMessagesByDay,
  latestMessageUri,
  mergeMessages,
} from '../chatLog';
import { sendChatMessage } from '../chatUpload';
import { reservationQueries } from '../queryKeys';
import { isChatAvailable } from '../reservationChat';
import { useReservationChatStickyDay } from '../useReservationChatStickyDay';
import { useStickToLatestMessage } from '../useStickToLatestMessage';
import { useCurrentUser } from '../useCurrentUser';
import { usePageVisible } from '../usePageVisible';
import type { MessageDto, ReservationDto } from '../types';
import { ChatAttachmentPreview, Avatar } from '../../../components/ryden';
import { wrapTabTarget } from '../../../components/ryden/primitives/focusTrap';

const POLL_INTERVAL_MS = 5000;
const PHONE_WIDTH_QUERY = '(max-width: 575.98px)';
const SHEET_OPEN_CLASS = 'reservation-chat-sheet-open';

function subscribePhoneWidth(onChange: () => void): () => void {
  if (typeof window.matchMedia !== 'function') return () => {};
  const query = window.matchMedia(PHONE_WIDTH_QUERY);
  query.addEventListener('change', onChange);
  return () => query.removeEventListener('change', onChange);
}

function isPhoneWidth(): boolean {
  return typeof window.matchMedia === 'function' && window.matchMedia(PHONE_WIDTH_QUERY).matches;
}

interface PageLinks {
  prev?: string;
  next?: string;
}

function messageBody(msg: MessageDto): string {
  return (msg.body ?? '').trim();
}

function ChatMessageBubble({
  msg,
  mine,
  locale,
}: {
  msg: MessageDto;
  mine: boolean;
  locale: string;
}) {
  const { t } = useTranslation();
  const bodyText = messageBody(msg);
  const attachmentUri = msg.hasAttachment ? msg.links.attachment : undefined;
  const mediaOnly = attachmentUri != null && !bodyText;
  const [visualOnly, setVisualOnly] = useState(false);

  const bubbleClass = [
    'reservation-chat__bubble',
    mine ? 'reservation-chat__bubble--mine' : 'reservation-chat__bubble--theirs',
    attachmentUri ? 'reservation-chat__bubble--has-attachment' : '',
    mediaOnly ? 'reservation-chat__bubble--media-only' : '',
    mediaOnly && visualOnly ? 'reservation-chat__bubble--visual-only' : '',
  ]
    .filter(Boolean)
    .join(' ');

  const meta = (
    <div className="reservation-chat__meta">
      <span className="reservation-chat__time">{formatTime(msg.createdAt, locale)}</span>
      {mine ? (
        <>
          <span
            className={`reservation-chat__receipt bi ${msg.seen ? 'reservation-chat__receipt--seen bi-check2-all' : 'bi-check2'}`}
            aria-hidden="true"
          />
          <span className="visually-hidden">{t(msg.seen ? 'res.chat.receiptSeen' : 'res.chat.receiptSent')}</span>
        </>
      ) : null}
    </div>
  );

  return (
    <div
      className={`reservation-chat__message mb-2${mine ? ' reservation-chat__message--mine' : ''}`}
      data-message-id={idFromUri(msg.links.self) ?? undefined}
    >
      <div className={bubbleClass}>
        {attachmentUri ? (
          <ChatAttachmentPreview
            attachmentUri={attachmentUri}
            attachmentMeta={msg.attachment ?? undefined}
            onVisualKind={setVisualOnly}
          />
        ) : null}
        {bodyText ? (
          attachmentUri ? (
            <div className="reservation-chat__bubble-footer">
              <span className="reservation-chat__bubble-text reservation-chat__attachment-caption">{bodyText}</span>
              {meta}
            </div>
          ) : (
            <>
              <span className="reservation-chat__bubble-text">{bodyText}</span>
              {meta}
            </>
          )
        ) : (
          meta
        )}
      </div>
    </div>
  );
}

export interface CounterpartyChatInfo {
  name: string;
  forename?: string;
  surname?: string;
  avatarUrl?: string | null;
}

export interface ReservationChatPanelProps {
  reservation: ReservationDto;
  expanded: boolean;
  onExpandedChange: (expanded: boolean) => void;
  counterparty?: CounterpartyChatInfo;
}

function ChatAvatar({
  avatarUrl,
  forename,
  surname,
  className,
}: {
  avatarUrl?: string | null;
  forename?: string;
  surname?: string;
  className: string;
}) {
  return (
    <Avatar
      src={avatarUrl}
      forename={forename}
      surname={surname}
      className={className}
      imgClassName={className}
      placeholderClassName={`${className} reservation-chat-header__avatar--placeholder d-flex align-items-center justify-content-center`}
      barePhoto
      iconFallback
    />
  );
}

export default function ReservationChatPanel({
  reservation,
  expanded,
  onExpandedChange,
  counterparty,
}: ReservationChatPanelProps) {
  const { t, i18n } = useTranslation();
  const { messageMaxLength } = useClientConfig().chat;
  const { uri: myUri } = useCurrentUser();
  const messagesUri = reservation.links.messages;
  const chatAvailable = isChatAvailable(reservation);

  const [messages, setMessages] = useState<MessageDto[]>([]);
  const [pageLinks, setPageLinks] = useState<PageLinks>({});
  const [body, setBody] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [loading, setLoading] = useState(true);
  const [paging, setPaging] = useState(false);
  const [sending, setSending] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState<number | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [sendError, setSendError] = useState<string | null>(null);
  const [dropOverlayVisible, setDropOverlayVisible] = useState(false);

  const messagesRef = useRef<HTMLDivElement>(null);
  const threadRef = useRef<HTMLDivElement>(null);
  const shownMessagesRef = useRef<MessageDto[]>(messages);
  shownMessagesRef.current = messages;
  const fileInputRef = useRef<HTMLInputElement>(null);
  const dragDepthRef = useRef(0);
  const onLastPage = !pageLinks.next;

  const hasMessages = !loading && messages.length > 0;
  const phoneWidth = useSyncExternalStore(subscribePhoneWidth, isPhoneWidth, () => false);
  const sheetOpen = expanded && phoneWidth;
  const openView = expanded ? (sheetOpen ? 'sheet' : 'window') : null;
  const { stickyDayKey, dayBarScrolling, showDayBar, registerSeparator, syncStickyToLastDay } =
    useReservationChatStickyDay(messagesRef, openView, hasMessages);

  // Messages are read only while the chat is open in a visible tab: then they are polled and marked as seen.
  const pageVisible = usePageVisible();
  const reading = expanded && pageVisible;
  const readingRef = useRef(reading);
  readingRef.current = reading;
  const myUriRef = useRef(myUri);
  myUriRef.current = myUri;

  // Stable on purpose (it reads refs): a new identity would reload the history.
  const acknowledgeReceipts = useCallback((loaded: MessageDto[]) => {
    if (!readingRef.current) return;
    const target = lastUnseenReceived(loaded, myUriRef.current);
    if (!target?.links.self) return;
    void markMessageSeen(target.links.self).catch(() => {
      /* background read receipt: never blocks the chat */
    });
  }, []);

  const loadLatest = useCallback(async () => {
    if (!messagesUri) return;
    try {
      const res = await listMessagesLatestPage(messagesUri);
      setMessages(res.data ?? []);
      setPageLinks({ prev: res.page.prev, next: res.page.next });
      setLoadError(null);
      acknowledgeReceipts(res.data ?? []);
    } catch (err) {
      if (err instanceof ApiError && err.code === 'reservation.chat.notAvailable') {
        setLoadError(null);
        setMessages([]);
        return;
      }
      setLoadError(t('res.chat.loadError'));
    } finally {
      setLoading(false);
    }
  }, [messagesUri, t, acknowledgeReceipts]);

  useEffect(() => {
    if (!chatAvailable || !messagesUri) {
      setLoading(false);
      return;
    }
    setLoading(true);
    void loadLatest();
  }, [chatAvailable, loadLatest, messagesUri]);

  // Opening the chat (or coming back to its tab) reads what was already loaded.
  useEffect(() => {
    if (reading) acknowledgeReceipts(shownMessagesRef.current);
  }, [reading, acknowledgeReceipts]);

  useEffect(() => {
    if (!messagesUri || !onLastPage || !chatAvailable || !reading) return;
    const timer = window.setInterval(() => {
      const shown = shownMessagesRef.current;
      // Poll even when the thread is empty (no cursor: the first page): otherwise the first
      // message from the counterparty never appears until remount/reload.
      void pollMessagesAfter(messagesUri, latestMessageUri(shown))
        .then((fresh) => {
          if (fresh.length === 0) return;
          setMessages((cur) => mergeMessages(cur, fresh));
          acknowledgeReceipts(fresh);
        })
        .catch(() => {
          /* background poll: the next tick retries */
        });
      if (awaitsSeenReceipt(shown, myUri)) {
        void listMessagesLatestPage(messagesUri)
          .then((res) => {
            if (res.data?.length) {
              setMessages((cur) => mergeMessages(cur, res.data as MessageDto[]));
              acknowledgeReceipts(res.data as MessageDto[]);
            }
          })
          .catch(() => {
            /* background poll: the next tick retries */
          });
      }
    }, POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [messagesUri, onLastPage, chatAvailable, reading, acknowledgeReceipts, myUri]);

  useEffect(() => {
    if (onLastPage) {
      syncStickyToLastDay();
    }
  }, [messages.length, onLastPage, syncStickyToLastDay]);

  const { onScroll, goToLatest, scrollToEndIfThere } = useStickToLatestMessage(
    messagesRef,
    threadRef,
    openView,
    messages,
  );
  const sheetRef = useRef<HTMLDivElement>(null);
  const launcherRef = useRef<HTMLButtonElement>(null);
  const composerRef = useRef<HTMLTextAreaElement>(null);
  const sheetWasOpenRef = useRef(false);

  useLayoutEffect(() => {
    const field = composerRef.current;
    if (!field) return;
    field.style.height = '';
    if (!body) return;
    const borders = field.offsetHeight - field.clientHeight;
    field.style.height = `${field.scrollHeight + Math.max(0, borders)}px`;
    // Measuring at one row enlarges the log for an instant, and the browser may pull its scroll up.
    scrollToEndIfThere();
  }, [body, openView, scrollToEndIfThere]);

  const sheetTitleId = useId();
  const carUri = reservation.links.car;
  const carQuery = useQuery({
    ...reservationQueries.car(carUri),
    enabled: sheetOpen && Boolean(carUri),
  });

  useEffect(() => {
    if (!sheetOpen) return;
    const active = document.activeElement;
    const opener = active instanceof HTMLElement && active !== document.body ? active : null;
    const root = document.documentElement;
    const scrollY = window.scrollY;
    root.classList.add(SHEET_OPEN_CLASS);
    sheetRef.current?.focus();
    return () => {
      root.classList.remove(SHEET_OPEN_CLASS);
      if (window.scrollY !== scrollY) window.scrollTo(0, scrollY);
      // The launcher unmounts as the sheet opens, so focus is already on <body> when it opened it.
      const target = opener?.isConnected ? opener : launcherRef.current;
      target?.focus({ preventScroll: true });
    };
  }, [sheetOpen]);

  useEffect(() => {
    // Still expanded after the sheet closed means the viewport widened: the chat is now the floating window.
    if (!sheetOpen && sheetWasOpenRef.current && expanded) composerRef.current?.focus({ preventScroll: true });
    sheetWasOpenRef.current = sheetOpen;
  }, [sheetOpen, expanded]);

  useEffect(() => {
    if (!sheetOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onExpandedChange(false);
      if (e.key === 'Tab' && sheetRef.current) {
        const target = wrapTabTarget(sheetRef.current, document.activeElement, e.shiftKey);
        if (target) {
          e.preventDefault();
          target.focus();
        }
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [sheetOpen, onExpandedChange]);

  const clearPendingFile = () => {
    setFile(null);
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const setPendingFile = (next: File | null) => {
    if (!next) {
      clearPendingFile();
      return;
    }
    const validation = validateChatFile(next);
    if (validation === 'tooLarge') {
      setSendError(t('res.chat.tooLarge', { max: chatLimits().maxAttachmentMegabytes }));
      return;
    }
    if (validation === 'invalidType') {
      setSendError(t('res.chat.invalidType'));
      return;
    }
    setSendError(null);
    setFile(next);
  };

  const showDropOverlay = (visible: boolean) => {
    setDropOverlayVisible(visible);
  };

  const handleDragEnter = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    dragDepthRef.current += 1;
    if (dragDepthRef.current === 1) showDropOverlay(true);
  };

  const handleDragLeave = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    dragDepthRef.current = Math.max(0, dragDepthRef.current - 1);
    if (dragDepthRef.current === 0) showDropOverlay(false);
  };

  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    if (e.dataTransfer) e.dataTransfer.dropEffect = 'copy';
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    dragDepthRef.current = 0;
    showDropOverlay(false);
    const dropped = e.dataTransfer?.files?.[0];
    if (dropped) setPendingFile(dropped);
  };

  const goToPage = async (link: string | undefined) => {
    if (!link || paging) return;
    setPaging(true);
    try {
      const res = await sessionClient.follow<MessageDto[]>(link, { accept: MediaTypes.messageList });
      goToLatest();
      setMessages(res.data ?? []);
      setPageLinks({ prev: res.page.prev, next: res.page.next });
      setLoadError(null);
    } catch {
      setLoadError(t('res.chat.loadError'));
    } finally {
      setPaging(false);
    }
  };

  const onSend = async (e?: React.FormEvent) => {
    e?.preventDefault();
    if (!messagesUri || sending || uploading) return;
    const trimmed = body.trim();
    if (!trimmed && !file) return;

    if (file) {
      const validation = validateChatFile(file);
      if (validation === 'tooLarge') {
        setSendError(t('res.chat.tooLarge', { max: chatLimits().maxAttachmentMegabytes }));
        return;
      }
      if (validation === 'invalidType') {
        setSendError(t('res.chat.invalidType'));
        return;
      }
    }

    composerRef.current?.focus({ preventScroll: true });
    setSending(true);
    setSendError(null);
    const fileToSend = file;
    const caption = trimmed;
    clearPendingFile();
    setBody('');

    if (fileToSend) {
      setUploading(true);
      setUploadProgress(0);
      setSendError(t('res.chat.uploading'));
    }

    try {
      const res = await sendChatMessage(messagesUri, caption, fileToSend, {
        onProgress: fileToSend ? setUploadProgress : undefined,
      });
      setSendError(null);
      goToLatest();
      if (onLastPage && res.data) {
        setMessages((prev) => mergeMessages(prev, [res.data as MessageDto]));
      } else {
        await loadLatest();
      }
    } catch (err) {
      if (err instanceof Error && err.message === 'timeout') {
        setSendError(t('res.chat.uploadTimeout'));
      } else if (err instanceof ApiError) {
        setSendError(apiErrorMessage(t, err, 'res.chat.sendError'));
      } else {
        setSendError(t('res.chat.sendError'));
      }
      setBody((typed) => [caption, typed].filter(Boolean).join('\n'));
      if (fileToSend) setFile(fileToSend);
    } finally {
      setSending(false);
      setUploading(false);
      setUploadProgress(null);
    }
  };

  if (!chatAvailable || !messagesUri) {
    return null;
  }

  const dayGroups = groupMessagesByDay(messages);
  const composerDisabled = sending || uploading;
  const showEmptyState = !loading && messages.length === 0;
  const displayName = counterparty?.name?.trim() || t('res.chat.title');
  const sheetName = counterparty?.forename?.trim() || counterparty?.name?.trim();
  const reservationId = idFromUri(reservation.links.self);
  const carName = carQuery.data ? `${carQuery.data.brandName} ${carQuery.data.modelName}` : '';

  const chatShell = (
    <div
      className={`reservation-chat reservation-chat-page reservation-chat-shell${sheetOpen ? '' : ' p-3'} reservation-chat__drop-zone`}
      onDragEnter={handleDragEnter}
      onDragLeave={handleDragLeave}
      onDragOver={handleDragOver}
      onDrop={handleDrop}
    >
      <div
        className={`reservation-chat__drop-overlay${dropOverlayVisible ? '' : ' d-none'}`}
        aria-hidden={!dropOverlayVisible}
      >
        <span className="reservation-chat__drop-overlay-text">{t('res.chat.dropHint')}</span>
      </div>

      {loadError ? (
            <div className="reservation-chat-page__error text-danger small mb-2" role="alert">
              {loadError}
            </div>
          ) : null}

          <div className="reservation-chat__history-nav" aria-label={t('res.chat.loadOlder')}>
            <div className="reservation-chat__messages-stage">
              {!loading && pageLinks.prev ? (
                <div className="reservation-chat__load-page-host reservation-chat__load-page-host--older">
                  <button
                    type="button"
                    className="reservation-chat__load-page reservation-chat__load-page--older btn btn-sm btn-light border"
                    disabled={paging}
                    onClick={() => void goToPage(pageLinks.prev)}
                  >
                    <i className="bi bi-chevron-up" aria-hidden="true" />
                    <span className="reservation-chat__load-page-label">{t('res.chat.loadOlder')}</span>
                  </button>
                </div>
              ) : null}

              <div
                ref={messagesRef}
                className={[
                  'reservation-chat__messages',
                  'reservation-chat-page__messages',
                  loading || showEmptyState ? 'reservation-chat-page__messages--empty' : '',
                ]
                  .filter(Boolean)
                  .join(' ')}
                role="log"
                aria-live="polite"
                onScroll={onScroll}
              >
                <div ref={threadRef}>
                  {showDayBar ? (
                    <div
                      className={`reservation-chat-day-bar${dayBarScrolling ? ' reservation-chat-day-bar--scrolling' : ''}`}
                      aria-live="polite"
                    >
                      <span className="reservation-chat__day-pill reservation-chat-day-bar__label">
                        {stickyDayKey ? formatDayLabel(stickyDayKey, t, i18n.language) : ''}
                      </span>
                    </div>
                  ) : null}

                  {loading ? (
                    <p className="text-muted small mb-0 reservation-chat__empty">{t('res.detail.loading')}</p>
                  ) : null}

                  {showEmptyState ? (
                    <p className="text-muted small mb-0 reservation-chat__empty">{t('res.chat.empty')}</p>
                  ) : null}

                  {dayGroups.map((group) => (
                    <Fragment key={group.dayKey || 'sin-fecha'}>
                      <div
                        className="reservation-chat__day-separator"
                        data-day-key={group.dayKey}
                        ref={(node) => registerSeparator(group.dayKey, node)}
                      >
                        <span className="reservation-chat__day-pill reservation-chat__day-separator-pill">
                          {formatDayLabel(group.dayKey, t, i18n.language)}
                        </span>
                      </div>
                      <div className="reservation-chat__day-group" data-day-key={group.dayKey}>
                        {group.messages.map((msg) => {
                          const mine = sameResource(msg.links.sender, myUri);
                          return (
                            <ChatMessageBubble key={msg.links.self} msg={msg} mine={mine} locale={i18n.language} />
                          );
                        })}
                      </div>
                    </Fragment>
                  ))}
                </div>
              </div>

              {!loading && pageLinks.next ? (
                <div className="reservation-chat__load-page-host reservation-chat__load-page-host--newer">
                  <button
                    type="button"
                    className="reservation-chat__load-page reservation-chat__load-page--newer btn btn-sm btn-light border"
                    disabled={paging}
                    onClick={() => void goToPage(pageLinks.next)}
                  >
                    <i className="bi bi-chevron-down" aria-hidden="true" />
                    <span className="reservation-chat__load-page-label">{t('res.chat.loadNewer')}</span>
                  </button>
                </div>
              ) : null}
            </div>
          </div>

          {file ? (
            <div className="reservation-chat__pending" aria-live="polite">
              <span className="reservation-chat__pending-name">
                {file.name} ({formatFileSize(file.size)})
              </span>
              <button type="button" className="btn btn-sm btn-outline-secondary" onClick={clearPendingFile}>
                {t('res.chat.cancel')}
              </button>
            </div>
          ) : null}

          {uploadProgress != null ? (
            <div
              className="reservation-chat__upload-progress"
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={Math.round(uploadProgress)}
            >
              <div
                className="reservation-chat__upload-progress-bar"
                style={{ width: `${Math.min(100, Math.max(0, uploadProgress))}%` }}
              />
            </div>
          ) : null}

          <form
            onSubmit={(e) => void onSend(e)}
            className={`reservation-chat__composer reservation-chat-page__composer d-flex gap-2 align-items-end${sheetOpen ? '' : ' mt-3'}`}
          >
            <input
              ref={fileInputRef}
              type="file"
              hidden
              accept={CHAT_FILE_ACCEPT}
              onChange={(e) => setPendingFile(e.target.files?.[0] ?? null)}
            />
            <button
              type="button"
              className="btn btn-outline-secondary flex-shrink-0"
              title={t('res.chat.attach')}
              aria-label={t('res.chat.attach')}
              disabled={composerDisabled}
              onClick={() => fileInputRef.current?.click()}
            >
              <i className="bi bi-paperclip" aria-hidden="true" />
            </button>
            <label className="visually-hidden" htmlFor="chatBody">
              {t('res.chat.message')}
            </label>
            <textarea
              ref={composerRef}
              id="chatBody"
              className="form-control reservation-chat-page__input"
              rows={1}
              maxLength={messageMaxLength}
              value={body}
              onChange={(e) => setBody(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  void onSend();
                }
              }}
              placeholder={t('res.chat.placeholder')}
            />
            {sheetOpen ? (
              <button
                type="submit"
                className="btn btn-primary flex-shrink-0 reservation-chat-sheet__send"
                disabled={composerDisabled}
                aria-label={composerDisabled ? t('res.chat.sending') : t('res.chat.send')}
              >
                <i className="bi bi-send-fill" aria-hidden="true" />
              </button>
            ) : (
              <button type="submit" className="btn btn-primary flex-shrink-0" disabled={composerDisabled}>
                {sending || uploading ? t('res.chat.sending') : t('res.chat.send')}
              </button>
            )}
          </form>

      {sendError ? (
        <div className="reservation-chat-page__error text-danger small mt-2" role="alert">
          {sendError}
        </div>
      ) : null}
    </div>
  );

  if (sheetOpen) {
    return (
      <div
        ref={sheetRef}
        className="reservation-chat-sheet"
        role="dialog"
        aria-modal="true"
        aria-labelledby={sheetTitleId}
        tabIndex={-1}
      >
        <header className="reservation-chat-sheet__header">
          <button
            type="button"
            className="reservation-chat-sheet__close"
            onClick={() => onExpandedChange(false)}
          >
            <i className="bi bi-chevron-left" aria-hidden="true" />
            {t('common.close')}
          </button>
          <div className="reservation-chat-sheet__heading">
            <h2 id={sheetTitleId} className="reservation-chat-sheet__title text-truncate">
              {sheetName ? t('res.chat.sheetTitle', { name: sheetName }) : t('res.chat.title')}
            </h2>
            {reservationId ? (
              <p className="reservation-chat-sheet__subtitle text-truncate">
                {carName
                  ? t('res.chat.sheetSubtitle', { id: reservationId, car: carName })
                  : t('res.chat.sheetSubtitleNoCar', { id: reservationId })}
              </p>
            ) : null}
          </div>
        </header>
        <section className="reservation-chat-card reservation-chat-card--floating reservation-chat-card--sheet">
          <div className="reservation-chat-card__body">{chatShell}</div>
        </section>
      </div>
    );
  }

  return (
    <div
      className="reservation-chat-widget"
      role="complementary"
      aria-label={t('res.chat.title')}
      aria-expanded={expanded}
    >
      {!expanded ? (
        <button
          ref={launcherRef}
          type="button"
          className="reservation-chat-widget__launcher"
          onClick={() => onExpandedChange(true)}
          aria-expanded="false"
        >
          <ChatAvatar
            avatarUrl={counterparty?.avatarUrl}
            forename={counterparty?.forename}
            surname={counterparty?.surname}
            className="reservation-chat-widget__avatar rounded-circle flex-shrink-0"
          />
          <span className="reservation-chat-widget__launcher-name text-truncate">{displayName}</span>
          <i className="bi bi-chevron-up reservation-chat-widget__launcher-icon" aria-hidden="true" />
        </button>
      ) : (
        <div className="reservation-chat-widget__window">
          <header className="reservation-chat-widget__header">
            <ChatAvatar
              avatarUrl={counterparty?.avatarUrl}
              forename={counterparty?.forename}
              surname={counterparty?.surname}
              className="reservation-chat-widget__avatar rounded-circle flex-shrink-0"
            />
            <span className="reservation-chat-widget__header-name text-truncate">{displayName}</span>
            <button
              type="button"
              className="reservation-chat-widget__minimize"
              onClick={() => onExpandedChange(false)}
              aria-label={t('res.chat.minimize')}
            >
              <i className="bi bi-dash-lg" aria-hidden="true" />
            </button>
          </header>
          <section className="reservation-chat-card reservation-chat-card--floating">
            <div className="reservation-chat-card__body">{chatShell}</div>
          </section>
        </div>
      )}
    </div>
  );
}
