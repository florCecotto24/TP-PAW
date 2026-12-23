import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { ApiResponse } from '../../../api/client';
import type { UserDto } from '../../../api/types';
import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import type { MessageDto } from '../types';
import AdminChatMessage from './AdminChatMessage';

const SENDERS: Record<string, Partial<UserDto>> = {
  '/api/users/1': { forename: 'Ada', surname: 'Lovelace', deleted: false, links: { self: '/api/users/1' } },
  '/api/users/2': { forename: 'Deleted', surname: 'user', deleted: true, links: { self: '/api/users/2' } },
};

function renderMessage(sender: string) {
  const message: MessageDto = {
    body: 'Hola',
    createdAt: '2026-12-18T12:00:00Z',
    links: { self: '/api/reservations/1/messages/9', sender },
  };
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ul>
        <AdminChatMessage message={message} />
      </ul>
    </QueryClientProvider>,
  );
}

describe('AdminChatMessage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.spyOn(sessionClient, 'follow').mockImplementation(async (uri) => {
      const sender = SENDERS[uri as string];
      if (!sender) throw new Error(`no user at ${uri}`);
      return { data: sender } as unknown as ApiResponse<never>;
    });
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it.each([
    ['/api/users/1', 'Ada Lovelace'],
    ['/api/users/2', 'Usuario eliminado'],
    ['/api/users/3', 'Desconocido'],
  ])('testTheNameComesFromTheSenderLink (%s)', async (sender, name) => {
    // 1.Arrange — the senders of beforeEach; /users/3 cannot be read

    // 2.Act
    renderMessage(sender);

    // 3.Assert
    expect(await screen.findByText(name)).toBeInTheDocument();
  });

  it('testTheMessageShowsBeforeItsSenderLoads', () => {
    // 1.Arrange — the sender is still on its way

    // 2.Act
    renderMessage('/api/users/1');

    // 3.Assert
    expect(screen.getByText('Hola')).toBeInTheDocument();
    expect(screen.queryByText('Desconocido')).not.toBeInTheDocument();
  });
});
