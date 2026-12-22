/**
 * Builds a multipart body with its boundary. Jersey answers a 400 when the `Content-Type` arrives without one, so it is
 * not left to the browser.
 */

export type MultipartPart = {
  name: string;
  value: Blob | string | ArrayBuffer | Uint8Array;
  /** Without it the part has no file name (the JSON part `car`). */
  filename?: string;
  /** Type of the part; a Blob without it uses `value.type`. */
  contentType?: string;
};

function newBoundary(): string {
  const rand =
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID().replace(/-/g, '')
      : `${Date.now().toString(16)}${Math.random().toString(16).slice(2)}`;
  return `----RydenFormBoundary${rand}`;
}

/** CR, LF or quotes in a file name would break the multipart framing. */
export function sanitizeMultipartFilename(name: string): string {
  return name.replace(/[\r\n"]/g, '_');
}

async function partBytes(value: MultipartPart['value']): Promise<Uint8Array> {
  if (typeof value === 'string') {
    return new TextEncoder().encode(value);
  }
  if (value instanceof Uint8Array) {
    return value;
  }
  if (value instanceof ArrayBuffer) {
    return new Uint8Array(value);
  }
  // Blob / File
  return new Uint8Array(await value.arrayBuffer());
}

function partContentType(part: MultipartPart): string {
  if (part.contentType) return part.contentType;
  if (typeof part.value !== 'string'
    && !(part.value instanceof Uint8Array)
    && !(part.value instanceof ArrayBuffer)
    && 'type' in part.value
    && part.value.type) {
    return part.value.type;
  }
  return '';
}

/** The body and the `Content-Type` that names its boundary. The caller sends that header as it is. */
export async function encodeMultipart(
  parts: MultipartPart[],
): Promise<{ body: Uint8Array; contentType: string }> {
  const boundary = newBoundary();
  const enc = new TextEncoder();
  const chunks: Uint8Array[] = [];
  let total = 0;

  for (const part of parts) {
    let head = `--${boundary}\r\nContent-Disposition: form-data; name="${part.name}"`;
    if (part.filename != null && part.filename !== '') {
      head += `; filename="${sanitizeMultipartFilename(part.filename)}"`;
    }
    head += '\r\n';
    const partType = partContentType(part);
    if (partType) {
      head += `Content-Type: ${partType}\r\n`;
    }
    head += '\r\n';
    const headBytes = enc.encode(head);
    const valueBytes = await partBytes(part.value);
    const tail = enc.encode('\r\n');
    chunks.push(headBytes, valueBytes, tail);
    total += headBytes.length + valueBytes.length + tail.length;
  }
  const end = enc.encode(`--${boundary}--\r\n`);
  chunks.push(end);
  total += end.length;

  const body = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    body.set(chunk, offset);
    offset += chunk.length;
  }

  return {
    body,
    contentType: `multipart/form-data; boundary=${boundary}`,
  };
}
