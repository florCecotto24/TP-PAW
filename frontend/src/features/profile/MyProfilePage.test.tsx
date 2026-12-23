import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import RequireAuth from '../../components/RequireAuth';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyProfilePage from './MyProfilePage';
import { deleteProfilePicture, fetchUser, patchUser, uploadProfilePicture } from './api';
import type { UserDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  deleteProfilePicture: vi.fn(),
  fetchUser: vi.fn(),
  patchUser: vi.fn(),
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
    vi.unstubAllGlobals();
    useSessionStore.setState({
      status: 'anonymous', currentUser: null, currentUserUri: null, accessToken: null, refreshToken: null,
    });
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

  it('testARejectedNameReadsNextToItsField', async () => {
    // 1.Arrange
    answerOnlyTheExpectedCalls(`${USER_URI}/profile-picture?v=1`);
    vi.mocked(patchUser).mockRejectedValue(
      new ApiError(400, {
        status: 400,
        message: 'Validation failed.',
        errors: [{ field: 'forename', message: 'Sin caracteres especiales.' }],
      }),
    );
    renderProfile('/my-profile?edit=profile');
    fireEvent.change(screen.getByLabelText('Nombre'), { target: { value: '<b>Ada</b>' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('profile.common.save') }));

    // 3.Assert
    expect(await screen.findByText('Sin caracteres especiales.')).toBeTruthy();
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

  function LoginProbe() {
    return <p>{`login ${JSON.stringify(useLocation().state)}`}</p>;
  }

  /** The API once the password is changed: the PATCH goes through, and Basic answers `signIn`. */
  function answerThePasswordChange(signIn: () => Response) {
    useSessionStore.setState({ accessToken: 'access-1', refreshToken: 'refresh-1' });
    const user = userDto(`${USER_URI}/profile-picture?v=1`);
    vi.mocked(fetchUser).mockResolvedValue(user);
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      (init.headers as Headers).get('Authorization')?.startsWith('Basic ')
        ? signIn()
        : new Response(JSON.stringify(user), { status: 200 }));
  }

  function changePasswordInTheGuardedProfile() {
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter initialEntries={['/my-profile?edit=password']}>
          <Routes>
            <Route path="/my-profile" element={<RequireAuth><MyProfilePage /></RequireAuth>} />
            <Route path="/login" element={<LoginProbe />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );
    fireEvent.change(screen.getByLabelText('Contraseña actual'), { target: { value: 'old-pass-1234' } });
    fireEvent.change(screen.getByLabelText('Nueva contraseña'), { target: { value: 'new-pass-1234' } });
    fireEvent.change(screen.getByLabelText('Confirmar nueva contraseña'), { target: { value: 'new-pass-1234' } });
    fireEvent.click(screen.getByRole('button', { name: 'Cambiar contraseña' }));
  }

  it('testChangingThePasswordStaysInTheProfileAndReadsThatItWasSaved', async () => {
    // 1.Arrange
    answerThePasswordChange(() => new Response('{}', {
      status: 200,
      headers: {
        'X-Access-Token': 'access-2',
        'X-Refresh-Token': 'refresh-2',
        Link: `<${USER_URI}>; rel="authenticated-user"`,
      },
    }));

    // 2.Act
    changePasswordInTheGuardedProfile();

    // 3.Assert
    await waitFor(() => expect(useSessionStore.getState().refreshToken).toBe('refresh-2'));
    await waitFor(() => expect(useSessionStore.getState().status).toBe('authenticated'));
    expect(screen.getByText('Contraseña actualizada.')).toBeInTheDocument();
  });

  it('testASessionThatCannotBeRenewedAfterThePasswordChangeGoesToSignIn', async () => {
    // 1.Arrange
    answerThePasswordChange(() => new Response(JSON.stringify({ status: 429, code: 'login_rate_limited' }), { status: 429 }));

    // 2.Act
    changePasswordInTheGuardedProfile();

    // 3.Assert
    expect(await screen.findByText('login {"from":"/my-profile"}')).toBeInTheDocument();
    await waitFor(() => expect(useSessionStore.getState().refreshToken).toBeNull());
  });
});
