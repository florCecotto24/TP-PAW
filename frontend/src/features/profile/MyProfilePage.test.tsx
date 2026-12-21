import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyProfilePage from './MyProfilePage';

vi.mock('./hooks', () => ({
  useMyUserUri: () => '/users/7',
}));

vi.mock('./api', () => ({
  fetchUser: vi.fn().mockResolvedValue({
    email: 'ada@example.com',
    forename: 'Ada',
    surname: 'Lovelace',
    phoneNumber: '11223344',
    birthDate: '1990-01-01',
    about: '',
    cbu: '',
    licenseValidated: false,
    licenseUploaded: false,
    identityValidated: false,
    identityUploaded: false,
    hasProfilePicture: false,
    links: { self: '/users/7' },
  }),
  patchUser: vi.fn(),
  uploadProfilePicture: vi.fn(),
  deleteProfilePicture: vi.fn(),
  uploadDocument: vi.fn(),
  deleteDocument: vi.fn(),
  openDocument: vi.fn(),
}));

function LocationDisplay() {
  const location = useLocation();
  return <output aria-label="search">{location.search}</output>;
}

function renderProfile(initialEntry: string) {
  useSessionStore.setState({
    status: 'authenticated',
    currentUser: {
      forename: 'Ada',
      surname: 'Lovelace',
      email: 'ada@example.com',
      links: { self: '/users/7' },
    } as never,
  });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <LocationDisplay />
        <MyProfilePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('MyProfilePage edit mode URL state', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('en');
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ status: 'anonymous', currentUser: null });
  });

  it('testOpensProfileEditFormWhenUrlRequestsProfileEdit', () => {
    // 1.Arrange / 2.Act
    renderProfile('/my-profile?edit=profile');

    // 3.Assert
    expect(screen.getByLabelText('First name')).toBeInTheDocument();
  });

  it('testOpensPasswordFormWhenUrlRequestsPasswordEdit', () => {
    // 1.Arrange / 2.Act
    renderProfile('/my-profile?edit=password');

    // 3.Assert
    expect(screen.getByLabelText('Current password')).toBeInTheDocument();
  });

  it('testCancellingProfileEditRemovesEditParamFromUrl', () => {
    // 1.Arrange
    renderProfile('/my-profile?edit=profile');

    // 2.Act
    fireEvent.click(screen.getAllByRole('button', { name: 'Cancel' })[0]);

    // 3.Assert
    expect(screen.getByLabelText('search')).toHaveTextContent('');
  });
});
