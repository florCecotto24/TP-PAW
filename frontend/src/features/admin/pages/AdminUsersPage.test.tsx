import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../../api/types';
import { apiBasePath } from '../../../api/uri';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import AdminUsersPage from './AdminUsersPage';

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

let storedUser: UserDto = LUCIA;

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string) => `/${name}`,
}));

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  patchUser: async (self: string, body: Record<string, unknown>) => {
    const sent = JSON.stringify(body);
    if (self !== '/users/5') throw new Error('unexpected patch');
    if (sent === JSON.stringify({ blocked: true })) storedUser = { ...storedUser, blocked: true };
    else if (sent === JSON.stringify({ blocked: false })) storedUser = { ...storedUser, blocked: false };
    else if (sent === JSON.stringify({ role: 'admin' })) storedUser = { ...storedUser, role: 'admin' };
    else throw new Error('unexpected patch');
    return { data: undefined, status: 200, page: {}, headers: new Headers() };
  },
}));

vi.mock('../usePagedList', async (importOriginal) => {
  const { useState } = await import('react');
  return {
    ...(await importOriginal<typeof import('../usePagedList')>()),
    usePagedList: () => {
      const [, setReloads] = useState(0);
      return {
        items: [storedUser],
        page: { total: 1 },
        loading: false,
        error: null,
        reload: () => setReloads((n) => n + 1),
      };
    },
  };
});

function renderPage() {
  render(
    <MemoryRouter initialEntries={['/admin/users']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AdminUsersPage />
    </MemoryRouter>,
  );
}

function confirmInDialog(name: string) {
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name }));
}

describe('AdminUsersPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    storedUser = LUCIA;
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

    // 3.Assert
    const dialog = screen.getByRole('dialog', { name: 'Bloquear usuario' });
    expect(dialog).toHaveTextContent('¿Bloquear a Lucía Pérez (lucia@example.com)?');
  });

  it('testBlockedUserIsOfferedUnblockAfterConfirming', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 2.Act
    confirmInDialog('Bloquear');

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Desbloquear' })).toBeInTheDocument();
  });

  it('testBlockReportsSuccessAfterConfirming', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 2.Act
    confirmInDialog('Bloquear');

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent('Se bloqueó a Lucía Pérez.');
  });

  it('testCancelLeavesTheUserAlone', () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Bloquear' }));

    // 2.Act
    confirmInDialog('Volver');

    // 3.Assert
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Bloquear' })).toBeInTheDocument();
  });

  it('testUnblockAsksForConfirmation', () => {
    // 1.Arrange
    storedUser = { ...LUCIA, blocked: true };
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Desbloquear' }));

    // 3.Assert
    expect(screen.getByRole('dialog', { name: 'Desbloquear usuario' })).toBeInTheDocument();
  });

  it('testUnblockReportsSuccessAfterConfirming', async () => {
    // 1.Arrange
    storedUser = { ...LUCIA, blocked: true };
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Desbloquear' }));

    // 2.Act
    confirmInDialog('Desbloquear');

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent('Se desbloqueó a Lucía Pérez.');
  });

  it('testABlockedAdminIsNotOfferedToUnblockThemselves', () => {
    // 1.Arrange
    storedUser = { ...LUCIA, role: 'admin', blocked: true };
    useSessionStore.setState({ status: 'authenticated', currentUser: storedUser });

    // 2.Act
    renderPage();

    // 3.Assert
    expect(screen.getByText('Vos')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Desbloquear' })).not.toBeInTheDocument();
  });

  it('testAnotherBlockedAdminIsOfferedUnblock', () => {
    // 1.Arrange
    storedUser = { ...LUCIA, role: 'admin', blocked: true };
    useSessionStore.setState({ status: 'authenticated', currentUser: { ...LUCIA, links: { self: '/users/8' } } as UserDto });

    // 2.Act
    renderPage();

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Desbloquear' })).toBeInTheDocument();
  });

  it('testPromoteAsksForConfirmation', () => {
    // 1.Arrange
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Promover a admin' }));

    // 3.Assert
    expect(screen.getByRole('dialog', { name: 'Promover a admin' })).toBeInTheDocument();
  });

  it('testPromoteReportsSuccessAfterConfirming', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Promover a admin' }));

    // 2.Act
    confirmInDialog('Promover');

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent('Se promovió a Lucía Pérez a administrador.');
  });

  it('testPromotedUserIsOfferedRemovingTheAdminRole', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Promover a admin' }));

    // 2.Act
    confirmInDialog('Promover');

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Quitar admin' })).toBeInTheDocument();
  });

  it('testCancellingUnblockLeavesNoSuccessNotice', () => {
    // 1.Arrange
    storedUser = { ...LUCIA, blocked: true };
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Desbloquear' }));

    // 2.Act
    confirmInDialog('Volver');

    // 3.Assert
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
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
