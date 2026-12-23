/** Validates the files of the chat against the limits of GET /config. */

import { getClientConfig, megabytesToBytes } from '../../api/clientConfig';
import { IMAGE_ACCEPT, IMAGE_CONTENT_TYPES } from '../../api/imageContentTypes';
import { formatDecimal } from '../../i18n/numberFormat';

const MIN_UPLOAD_TIMEOUT_MS = 120_000;
const MS_PER_MEGABYTE = 5000;

const ALLOWED_CONTENT_TYPES: readonly string[] = [
  ...IMAGE_CONTENT_TYPES,
  'application/pdf',
  'application/msword',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/vnd.ms-excel',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  'application/vnd.ms-powerpoint',
  'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  'text/plain',
  'application/zip',
  'application/x-zip-compressed',
  'video/mp4',
  'video/webm',
  'video/quicktime',
];

const ALLOWED_EXTENSIONS: Record<string, true> = {
  jpg: true,
  jpeg: true,
  png: true,
  gif: true,
  webp: true,
  pdf: true,
  doc: true,
  docx: true,
  mp4: true,
  webm: true,
  mov: true,
  txt: true,
  zip: true,
  xls: true,
  xlsx: true,
  ppt: true,
  pptx: true,
};

/** Names a browser gives an allowed type without being on the list above. */
const TYPED_EXTENSIONS: readonly string[] = ['csv', 'log', 'jfif', 'jpe', 'pjpeg', 'pjp', 'm4v'];

export function chatLimits() {
  return getClientConfig().chat;
}

export function computeUploadTimeoutMs(maxAttachmentMb?: number): number {
  const mb = maxAttachmentMb ?? chatLimits().maxAttachmentMegabytes;
  const safe = Number.isFinite(mb) ? mb : chatLimits().maxAttachmentMegabytes;
  return Math.max(MIN_UPLOAD_TIMEOUT_MS, safe * MS_PER_MEGABYTE);
}

function fileExtension(name: string): string {
  const lower = name.toLowerCase();
  const dot = lower.lastIndexOf('.');
  return dot >= 0 ? lower.slice(dot + 1) : '';
}

/**
 * The rule of the server: the name decides when the browser does not know the type, and otherwise it still cannot
 * carry another extension, because the other party downloads the file under it.
 */
export function isAllowedChatFile(file: File): boolean {
  const type = (file.type || '').toLowerCase();
  if (!type || type === 'application/octet-stream') return ALLOWED_EXTENSIONS[fileExtension(file.name)] === true;
  if (!ALLOWED_CONTENT_TYPES.includes(type)) return false;
  const extension = fileExtension(file.name.replace(/[.\s]+$/, ''));
  return !extension || ALLOWED_EXTENSIONS[extension] === true || TYPED_EXTENSIONS.includes(extension);
}

export type ChatFileValidationError = 'invalidType' | 'tooLarge' | 'empty';

export type ChatAttachmentKind = 'image' | 'pdf' | 'document' | 'video' | 'generic';

export interface ChatAttachmentMeta {
  fileName: string;
  contentType: string;
  sizeBytes: number;
  kind: ChatAttachmentKind;
}

export function chatAttachmentTypeLabel(
  kind: ChatAttachmentKind | undefined,
  contentType: string | undefined,
  t: (key: string) => string,
): string {
  switch (kind) {
    case 'pdf':
      return t('res.chat.attachmentKind.pdf');
    case 'image':
      return t('res.chat.attachmentKind.image');
    case 'document':
      return t('res.chat.attachmentKind.document');
    case 'video':
      return t('res.chat.attachmentKind.video');
    case 'generic':
      return t('res.chat.attachmentKind.generic');
    default:
      break;
  }
  const mime = (contentType ?? '').toLowerCase();
  if (mime === 'application/pdf' || mime.includes('pdf')) return t('res.chat.attachmentKind.pdf');
  if (mime.startsWith('image/')) return t('res.chat.attachmentKind.image');
  if (mime.startsWith('video/')) return t('res.chat.attachmentKind.video');
  return t('res.chat.attachmentKind.generic');
}

export function chatAttachmentMetaLine(
  meta: ChatAttachmentMeta,
  t: (key: string) => string,
): string {
  const typeLabel = chatAttachmentTypeLabel(meta.kind, meta.contentType, t);
  const sizeLabel = formatFileSize(meta.sizeBytes);
  return sizeLabel ? `${typeLabel} · ${sizeLabel}` : typeLabel;
}

export function validateChatFile(
  file: File | null | undefined,
  maxAttachmentMb?: number,
): ChatFileValidationError | null {
  if (!file) return 'invalidType';
  const mb = maxAttachmentMb ?? chatLimits().maxAttachmentMegabytes;
  const maxBytes = megabytesToBytes(mb);
  if (file.size === 0) return 'empty';
  if (file.size > maxBytes) return 'tooLarge';
  if (!isAllowedChatFile(file)) return 'invalidType';
  return null;
}

export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${formatDecimal(bytes / 1024)} KB`;
  return `${formatDecimal(bytes / (1024 * 1024))} MB`;
}

export const CHAT_FILE_ACCEPT =
  `${IMAGE_ACCEPT},application/pdf,.doc,.docx,video/mp4,video/webm,video/quicktime,.txt,.zip,.xls,.xlsx,.ppt,.pptx`;
