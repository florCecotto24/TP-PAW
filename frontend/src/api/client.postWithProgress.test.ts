import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { HypermediaClient } from './client';

interface FakeReply {
  status: number;
  body?: unknown;
  headers?: Record<string, string>;
  /** Upload progress events, as [loaded, total], fired before the response. */
  progress?: Array<[number, number]>;
}

type FakeServer = (request: { url: string; headers: Record<string, string> }) => FakeReply;

/** Stand-in for XMLHttpRequest: answers each request from {@link FakeXhr.server}. */
class FakeXhr {
  static server: FakeServer = () => ({ status: 500 });

  status = 0;
  responseText = '';
  timeout = 0;
  upload: { onprogress: ((ev: { lengthComputable: boolean; loaded: number; total: number }) => void) | null } = {
    onprogress: null,
  };
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
  ontimeout: (() => void) | null = null;

  private url = '';
  private readonly requestHeaders: Record<string, string> = {};
  private responseHeaders = '';

  open(_method: string, url: string): void {
    this.url = url;
  }

  setRequestHeader(name: string, value: string): void {
    this.requestHeaders[name] = value;
  }

  getAllResponseHeaders(): string {
    return this.responseHeaders;
  }

  send(): void {
    const reply = FakeXhr.server({ url: this.url, headers: this.requestHeaders });
    queueMicrotask(() => {
      for (const [loaded, total] of reply.progress ?? []) {
        this.upload.onprogress?.({ lengthComputable: true, loaded, total });
      }
      this.status = reply.status;
      this.responseText = reply.body === undefined ? '' : JSON.stringify(reply.body);
      this.responseHeaders = Object.entries(reply.headers ?? {})
        .map(([name, value]) => `${name}: ${value}`)
        .join('\r\n');
      this.onload?.();
    });
  }
}

const MESSAGE_TYPE = 'application/vnd.paw.message.v1+json';
const MULTIPART_TYPE = 'multipart/form-data; boundary=ryden';
const PAYLOAD = new TextEncoder().encode('--ryden--');

describe('HypermediaClient.postWithProgress', () => {
  const session = { access: 'old-access', refresh: 'refresh-1' };
  let client: HypermediaClient;

  beforeEach(() => {
    session.access = 'old-access';
    session.refresh = 'refresh-1';
    client = new HypermediaClient({
      getAccessToken: () => session.access,
      getRefreshToken: () => session.refresh,
      onTokens: (access, refresh) => {
        session.access = access;
        session.refresh = refresh;
      },
    });
    vi.stubGlobal('XMLHttpRequest', FakeXhr);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function upload(onProgress?: (percent: number | null) => void) {
    return client.postWithProgress('/reservations/7/messages', PAYLOAD, {
      accept: MESSAGE_TYPE,
      contentType: MULTIPART_TYPE,
      timeoutMs: 1_000,
      onProgress,
    });
  }

  it('testPostWithProgressReturnsTheCreatedMessage', async () => {
    // 1.Arrange
    FakeXhr.server = () => ({
      status: 201,
      body: { body: 'hola' },
      headers: { Location: '/reservations/7/messages/3' },
    });

    // 2.Act
    const res = await upload();

    // 3.Assert
    expect(res.data).toEqual({ body: 'hola' });
    expect(res.location).toBe('/reservations/7/messages/3');
  });

  it('testPostWithProgressRetriesTheUploadWithTheRefreshTokenAfterA401', async () => {
    // 1.Arrange — the access expired; the refresh is accepted on the same endpoint and rotates the pair.
    const sent: Array<string | undefined> = [];
    FakeXhr.server = ({ headers }) => {
      sent.push(headers.Authorization);
      return headers.Authorization === 'Bearer refresh-1'
        ? {
            status: 201,
            body: { body: 'hola' },
            headers: { 'X-Access-Token': 'new-access', 'X-Refresh-Token': 'refresh-2' },
          }
        : { status: 401 };
    };

    // 2.Act
    const res = await upload();

    // 3.Assert
    expect(res.status).toBe(201);
    expect(sent).toEqual(['Bearer old-access', 'Bearer refresh-1']);
    expect(session).toEqual({ access: 'new-access', refresh: 'refresh-2' });
  });

  it('testPostWithProgressAbsorbsRotatedTokens', async () => {
    // 1.Arrange
    FakeXhr.server = () => ({
      status: 201,
      body: { body: 'hola' },
      headers: { 'X-Access-Token': 'access-2', 'X-Refresh-Token': 'refresh-2' },
    });

    // 2.Act
    await upload();

    // 3.Assert
    expect(session).toEqual({ access: 'access-2', refresh: 'refresh-2' });
  });

  it('testPostWithProgressReportsUploadProgress', async () => {
    // 1.Arrange
    FakeXhr.server = () => ({ status: 201, body: {}, progress: [[50, 100], [100, 100]] });
    const reported: Array<number | null> = [];

    // 2.Act
    await upload((percent) => reported.push(percent));

    // 3.Assert
    expect(reported).toEqual([0, 50, 100, null]);
  });

  it('testPostWithProgressRejectsWithTheApiErrorCode', async () => {
    // 1.Arrange
    FakeXhr.server = () => ({
      status: 413,
      body: { status: 413, code: 'chat.attachment.tooLarge', message: 'Too large' },
    });

    // 2.Act / 3.Assert
    await expect(upload()).rejects.toMatchObject({ status: 413, code: 'chat.attachment.tooLarge' });
  });
});
