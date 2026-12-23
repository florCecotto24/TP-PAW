import { sessionClient } from '../session/sessionStore';
import type { ApiResponse } from './client';
import { MediaTypes } from './mediaTypes';

// Requests on a user that several features make. Each caller types the answer with the fields it reads.

/** The private view, which the API gives only to that user and to an admin. */
export function getPrivateUser<T>(userUri: string): Promise<ApiResponse<T>> {
  return sessionClient.get<T>(userUri, { accept: MediaTypes.userPrivate });
}

/** Sends only the fields that change; the answer is the private view. */
export function patchPrivateUser<T>(userUri: string, patch: object): Promise<ApiResponse<T>> {
  return sessionClient.patch<T>(userUri, patch, {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.userPrivate,
  });
}

/** PUT of a license or identity document to its link, in the type of the file. */
export function putUserDocument(documentLink: string, file: File): Promise<ApiResponse<unknown>> {
  return sessionClient.request(documentLink, {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}
