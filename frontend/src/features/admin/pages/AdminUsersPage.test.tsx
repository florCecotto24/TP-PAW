import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../../api/types';
import { apiBasePath } from '../../../api/uri';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import AdminUsersPage from './AdminUsersPage';

type PatchCall = { self: string; body: unknown };

const patchCalls: PatchCall[] = [];

const LUCIA = {
  forename: 'Lucía',
  surname: 'Pérez',
  email: 'lucia@example.com',
  role: 'user',
  blocked: false,
  licenseValidated: false,
  identityValidated: false,
  links: { self: '/users/5' },
} as unknown as UserDto;

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string) => `/${name}`,
}));

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  patchUser: async (self: string, body: unknown) => {
    patchCalls.push({ self, body });
    return { data: undefined, status: 200, page: {}, headers: new Headers() };
  },
}));

vi.mock('../usePagedList', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../usePagedList')>()),
  usePagedList: () => ({ items: [LUCIA], page: { total: 1 }, loading: false, error: null, reload: () => undefined }),
}));

function renderPage() {
  render(
    <MemoryRouter initialEntries={['/admin/users']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AdminUsersPage />
    </MemoryRouter>,
  );
}

describe('AdminUsersPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    patchCalls.length = 0;
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ status: 'anonymous', currentUserUri: null, currentUser: null });
  });

  it('testBlockAsksForConfirmationNamingTheUser', () => {
    // 1.Arrange
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 3.Assert — the dialog names the user and nothing was sent yet
    const dialog = screen.getByRole('dialog', { name: 'Bloquear usuario' });
    expect(dialog).toHaveTextContent('¿Bloquear a Lucía Pérez (lucia@example.com)?');
    expect(patchCalls).toEqual([]);
  });

  it('testBlockRunsAfterConfirming', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 2.Act
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Bloquear' }));

    // 3.Assert
    await vi.waitFor(() => expect(patchCalls).toEqual([{ self: '/users/5', body: { blocked: true } }]));
  });

  it('testCancelLeavesTheUserAlone', () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 2.Act
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Volver' }));

    // 3.Assert
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(patchCalls).toEqual([]);
  });

  it('testSelfBadgeMatchesCurrentUserAcrossAbsoluteAndRelativeUris', () => {
    // 1.Arrange
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: {
        role: 'admin',
        links: { self: `http://localhost${apiBasePath()}/users/5` },
      } as unknown as UserDto,
    });

    // 2.Act
    renderPage();

    // 3.Assert
    expect(screen.getByText('Vos')).toBeInTheDocument();
  });

  it('testSelfBadgeDoesNotMatchDifferentCollectionWithSameTrailingId', () => {
    // 1.Arrange
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: {
        role: 'admin',
        links: { self: '/cars/5' },
      } as unknown as UserDto,
    });

    // 2.Act
    renderPage();

    // 3.Assert
    expect(screen.queryByText('Vos')).not.toBeInTheDocument();
  });
});
