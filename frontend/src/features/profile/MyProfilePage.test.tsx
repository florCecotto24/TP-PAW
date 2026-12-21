import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyProfilePage from './MyProfilePage';
import { fetchUser, uploadProfilePicture } from './api';
import type { UserDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  fetchUser: vi.fn(),
  uploadProfilePicture: vi.fn(),
}));

const USER_URI = '/paw-2026a-08/api/users/13';

function userDto(pictureLink: string): UserDto {
  return {
    forename: 'Ada',
    surname: 'Lovelace',
    email: 'ada@example.com',
    memberSince: '2026-03-01',
    emailVerified: true,
    deleted: false,
    hasProfilePicture: true,
    ratingAsOwner: null,
    ratingAsRider: null,
    links: { self: USER_URI, profilePicture: pictureLink },
  } as UserDto;
}

function renderProfile() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MyProfilePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function pickFile(file: File) {
  const input = document.querySelector('input[type="file"]') as HTMLInputElement;
  fireEvent.change(input, { target: { files: [file] } });
}

describe('MyProfilePage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({
      status: 'authenticated',
      currentUserUri: USER_URI,
      currentUser: userDto(`${USER_URI}/profile-picture?v=1`) as never,
    });
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
  });

  it('testUploadingThePictureLeavesTheNewUserLinkInTheSession', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(userDto(`${USER_URI}/profile-picture?v=2`));
    vi.mocked(uploadProfilePicture).mockResolvedValue(undefined);
    renderProfile();

    // 2.Act
    pickFile(new File(['x'], 'me.png', { type: 'image/png' }));

    // 3.Assert
    await waitFor(() =>
      expect(useSessionStore.getState().currentUser?.links?.profilePicture).toBe(`${USER_URI}/profile-picture?v=2`),
    );
    expect(await screen.findByText('Foto de perfil actualizada.')).toBeTruthy();
  });

  it('testARejectedPictureTypeReadsThatTheFileMustBeAnImage', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(userDto(`${USER_URI}/profile-picture?v=1`));
    vi.mocked(uploadProfilePicture).mockRejectedValue(
      new ApiError(400, { status: 400, message: 'Validation failed.', errors: [{ field: '', message: 'x' }] }),
    );
    renderProfile();

    // 2.Act
    pickFile(new File(['hello'], 'notes.txt', { type: 'text/plain' }));

    // 3.Assert
    expect(await screen.findByText('El archivo tiene que ser una imagen.')).toBeTruthy();
  });
});
