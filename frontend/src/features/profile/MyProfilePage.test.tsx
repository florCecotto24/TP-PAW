import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyProfilePage from './MyProfilePage';
import { deleteProfilePicture, fetchUser, uploadProfilePicture } from './api';
import type { UserDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  deleteProfilePicture: vi.fn(),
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
    licenseValidated: false,
    licenseUploaded: false,
    identityValidated: false,
    identityUploaded: false,
    ratingAsOwner: null,
    ratingAsRider: null,
    links: { self: USER_URI, profilePicture: pictureLink },
  } as UserDto;
}

function LocationDisplay() {
  const location = useLocation();
  return <output aria-label="search">{location.search}</output>;
}

function renderProfile(initialEntry = '/my-profile') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <LocationDisplay />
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
    useSessionStore.setState({ status: 'anonymous', currentUser: null, currentUserUri: null });
  });

  const PICTURE = new File(['x'], 'me.png', { type: 'image/png' });

  function answerOnlyTheExpectedCalls(freshLink: string) {
    vi.mocked(fetchUser).mockImplementation(async (uri, options) => {
      if (uri !== USER_URI || JSON.stringify(options) !== JSON.stringify({ private: true })) {
        throw new Error('unexpected fetchUser');
      }
      return userDto(freshLink);
    });
  }

  function answerOnlyTheUploadOf(file: File, outcome: Error | undefined) {
    vi.mocked(uploadProfilePicture).mockImplementation(async (user, sent) => {
      if (user.links.self !== USER_URI || sent !== file) throw new Error('unexpected upload');
      if (outcome) throw outcome;
    });
  }

  it('testUploadingThePictureLeavesTheNewUserLinkInTheSession', async () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=2`);
    answerOnlyTheUploadOf(PICTURE, undefined);
    renderProfile();

    // 2.Act
    pickFile(PICTURE);

    // 3.Assert
    await waitFor(() =>
      expect(useSessionStore.getState().currentUser?.links?.profilePicture).toBe(`${USER_URI}/profile-picture?v=2`),
    );
    expect(await screen.findByText('Foto de perfil actualizada.')).toBeTruthy();
  });

  it('testARejectedPictureTypeReadsThatOnlyImagesAreAllowed', async () => {
    // 1.Arrange
    const notes = new File(['hello'], 'notes.txt', { type: 'text/plain' });
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);
    answerOnlyTheUploadOf(
      notes,
      new ApiError(415, { status: 415, message: 'Unsupported Media Type' }),
    );
    renderProfile();

    // 2.Act
    pickFile(notes);

    // 3.Assert
    expect(await screen.findByText(i18n.t('error.byCode.image.contentType.notImage'))).toBeTruthy();
  });

  it('testAnEmptyPictureDoesNotReadAsNotAnImage', async () => {
    // 1.Arrange
    const empty = new File([], 'empty.png', { type: 'image/png' });
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);
    answerOnlyTheUploadOf(
      empty,
      new ApiError(400, { status: 400, message: 'Validation failed.', errors: [{ field: 'body', message: 'x' }] }),
    );
    renderProfile();

    // 2.Act
    pickFile(empty);

    // 3.Assert
    await waitFor(() => expect(screen.getByRole('alert')).toBeTruthy());
    expect(screen.queryByText(i18n.t('error.byCode.image.contentType.notImage'))).toBeNull();
  });

  it('testEveryDialogOfTheProfileHasItsOwnId', () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);

    // 2.Act
    renderProfile();

    // 3.Assert
    const ids = Array.from(document.querySelectorAll('[data-modal]'), (dialog) => dialog.id);
    expect(ids).toContain('profileRemoveDocumentModal-license');
    expect(ids).toContain('profileRemoveDocumentModal-identity');
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('testOpensProfileEditFormWhenUrlRequestsProfileEdit', () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);

    // 2.Act
    renderProfile('/my-profile?edit=profile');

    // 3.Assert
    expect(screen.getByLabelText('Nombre')).toBeInTheDocument();
  });

  it('testOpensPasswordFormWhenUrlRequestsPasswordEdit', () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);

    // 2.Act
    renderProfile('/my-profile?edit=password');

    // 3.Assert
    expect(screen.getByLabelText('Contraseña actual')).toBeInTheDocument();
  });

  it('testCancellingProfileEditRemovesEditParamFromUrl', () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);
    renderProfile('/my-profile?edit=profile');

    // 2.Act
    fireEvent.click(screen.getAllByRole('button', { name: 'Cancelar' })[0]);

    // 3.Assert
    expect(screen.getByLabelText('search')).toHaveTextContent('');
  });

  it('testClickingRemoveProfilePictureOpensConfirmationBeforeDeleting', () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);
    vi.mocked(deleteProfilePicture).mockRejectedValue(new Error('should not delete before confirmation'));
    renderProfile();
    fireEvent.click(screen.getByRole('button', { name: 'Editar foto' }));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Quitar foto' }));

    // 3.Assert
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('¿Querés quitar tu foto de perfil?')).toBeInTheDocument();
    expect(screen.queryByText('Foto de perfil eliminada.')).toBeNull();
  });

  it('testConfirmingProfilePictureRemovalDeletesPictureAndUpdatesSession', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue({ ...userDto(`${USER_URI}/profile-picture?v=1`), hasProfilePicture: false });
    vi.mocked(deleteProfilePicture).mockImplementation(async (user) => {
      if (user.links.self !== USER_URI) throw new Error('unexpected delete');
    });
    renderProfile();
    fireEvent.click(screen.getByRole('button', { name: 'Editar foto' }));
    fireEvent.click(screen.getByRole('button', { name: 'Quitar foto' }));
    const dialog = screen.getByRole('dialog');

    // 2.Act
    fireEvent.click(within(dialog).getByRole('button', { name: 'Quitar foto' }));

    // 3.Assert
    expect(await screen.findByText('Foto de perfil eliminada.')).toBeInTheDocument();
    await waitFor(() =>
      expect(useSessionStore.getState().currentUser?.hasProfilePicture).toBe(false),
    );
  });
});
