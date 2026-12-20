import { sessionClient } from '../session/sessionStore';

const VIEWABLE_SIGNATURES: ReadonlyArray<{ mime: string; match: (bytes: Uint8Array) => boolean }> = [
  {
    mime: 'application/pdf',
    match: (b) => b.length >= 4 && b[0] === 0x25 && b[1] === 0x50 && b[2] === 0x44 && b[3] === 0x46,
  },
  {
    mime: 'image/jpeg',
    match: (b) => b.length >= 2 && b[0] === 0xff && b[1] === 0xd8,
  },
  {
    mime: 'image/png',
    match: (b) => b.length >= 4 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47,
  },
  {
    mime: 'image/gif',
    match: (b) => b.length >= 3 && b[0] === 0x47 && b[1] === 0x49 && b[2] === 0x46,
  },
  {
    mime: 'image/webp',
    match: (b) =>
      b.length >= 12
      && b[0] === 0x52
      && b[1] === 0x49
      && b[2] === 0x46
      && b[3] === 0x46
      && b[8] === 0x57
      && b[9] === 0x45
      && b[10] === 0x42
      && b[11] === 0x50,
  },
];

function defaultDownloadName(contentType: string, fileName?: string): string {
  if (fileName && fileName.includes('.')) return fileName;
  if (contentType.includes('pdf')) return 'document.pdf';
  if (contentType.startsWith('image/')) {
    const sub = contentType.split('/')[1]?.split(';')[0] ?? 'bin';
    return `document.${sub === 'jpeg' ? 'jpg' : sub}`;
  }
  return fileName ?? 'document';
}

function sniffViewableMime(bytes: Uint8Array): string | null {
  for (const { mime, match } of VIEWABLE_SIGNATURES) {
    if (match(bytes)) return mime;
  }
  return null;
}

/**
 * Only a PDF or a raster image, recognised by its bytes, opens in a tab. The declared type and the file name are
 * ignored: a page of this origin built from an uploaded file could read the session.
 */
async function resolveViewableMime(blob: Blob): Promise<string | null> {
  const header = new Uint8Array(await blob.slice(0, 12).arrayBuffer());
  return sniffViewableMime(header);
}

/**
 * Downloads an authenticated binary (KYC document, payment or refund receipt, chat attachment) through
 * {@link sessionClient.getBlobDownload} and opens it in a new tab or saves it with a sensible name.
 *
 * Uses a programmatic `<a>` instead of `window.open`: browsers block pop-ups opened after an `await`, which
 * made the UI report an error although the file had arrived.
 */
export async function openAuthenticatedBinary(path: string): Promise<boolean> {
  const download = await sessionClient.getBlobDownload(path);
  if (!download) return false;

  const { blob, fileName } = download;
  const viewableMime = await resolveViewableMime(blob);
  const typedBlob = new Blob([blob], { type: viewableMime ?? 'application/octet-stream' });
  const contentType = viewableMime ?? (blob.type || 'application/octet-stream');
  const objectUrl = URL.createObjectURL(typedBlob);
  const anchor = document.createElement('a');
  anchor.href = objectUrl;
  anchor.rel = 'noopener noreferrer';
  if (viewableMime) {
    anchor.target = '_blank';
  } else {
    anchor.download = defaultDownloadName(contentType, fileName);
  }
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000);
  return true;
}

// Exported for unit tests.
export const __testing = {
  sniffViewableMime,
  resolveViewableMime,
};
