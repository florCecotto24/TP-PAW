import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../../api/types';
import i18n from '../../../i18n';
import AdminUsersPage from './AdminUsersPage';

type PatchCall = { self: string; body: unknown };

const patchCalls: PatchCall[] = [];

let blockedUser = false;
let userRole = 'user';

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
  usePagedList: () => ({ items: [{ ...LUCIA, blocked: blockedUser, role: userRole }], page: { total: 1 }, loading: false, error: null, reload: () => undefined }),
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
    blockedUser = false;
    userRole = 'user';
  });

  afterEach(() => {
    cleanup();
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

  it('testUnblockAsksForConfirmationAndReportsSuccess', async () => {
    // 1.Arrange
    blockedUser = true;
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Desbloquear' }));
    expect(patchCalls).toEqual([]);
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Desbloquear' }));

    // 3.Assert
    await vi.waitFor(() => expect(patchCalls).toEqual([{ self: '/users/5', body: { blocked: false } }]));
    expect(await screen.findByRole('status')).toHaveTextContent('Se desbloqueó a Lucía Pérez.');
  });

  it('testPromoteAsksForConfirmationAndReportsSuccess', async () => {
    // 1.Arrange
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Promover a admin' }));
    expect(patchCalls).toEqual([]);
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Promover' }));

    // 3.Assert
    await vi.waitFor(() => expect(patchCalls).toEqual([{ self: '/users/5', body: { role: 'admin' } }]));
    expect(await screen.findByRole('status')).toHaveTextContent('Se promovió a Lucía Pérez a administrador.');
  });

  it('testCancellingUnblockDoesNotCallTheApi', () => {
    // 1.Arrange
    blockedUser = true;
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Desbloquear' }));

    // 2.Act
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Volver' }));

    // 3.Assert
    expect(patchCalls).toEqual([]);
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });
});
