import type { ApiResponse } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { encodeMultipart, type MultipartPart } from '../../api/multipart';
import { sessionClient } from '../../session/sessionStore';
import {
  chatLimits,
  computeUploadTimeoutMs,
} from './chatAttachment';
import type { MessageDto } from './types';

async function encodeChatMessageBody(
  text: string,
  file: File | null,
): Promise<{ body: Uint8Array; contentType: string }> {
  const parts: MultipartPart[] = [{ name: 'body', value: text ?? '' }];
  if (file) {
    parts.push({
      name: 'file',
      value: file,
      filename: file.name || 'attachment',
      contentType: file.type || 'application/octet-stream',
    });
  }
  return encodeMultipart(parts);
}

/** Sends a chat message and reports the progress of the upload, which fetch cannot do. */
export async function sendChatMessage(
  messagesUri: string,
  body: string,
  file: File | null,
  options?: {
    onProgress?: (percent: number | null) => void;
    maxAttachmentMb?: number;
  },
): Promise<ApiResponse<MessageDto>> {
  const { body: payload, contentType } = await encodeChatMessageBody(body, file);

  const maxMb = options?.maxAttachmentMb ?? chatLimits().maxAttachmentMegabytes;
  const timeoutMs = file ? computeUploadTimeoutMs(maxMb) : 60_000;

  return sessionClient.postWithProgress<MessageDto>(messagesUri, payload, {
    accept: MediaTypes.message,
    contentType,
    timeoutMs,
    onProgress: options?.onProgress,
  });
}
