import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import i18n from '../../i18n';
import PublicProfilePage from './PublicProfilePage';
import { fetchUser, fetchUserCars, getUserReviews } from './api';
import type { UserDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  fetchUser: vi.fn(),
  fetchUserCars: vi.fn(),
  getUserReviews: vi.fn(),
}));

const USER_URI = '/paw-2026a-08/api/users/13';

function userDto(overrides: Partial<UserDto>): UserDto {
  return {
    forename: 'Ada',
    surname: 'Lovelace',
    memberSince: '2026-03-01',
    emailVerified: true,
    deleted: false,
    ratingAsOwner: null,
    ratingAsRider: null,
    links: {
      self: USER_URI,
      profilePicture: `${USER_URI}/profile-picture`,
      cars: `/paw-2026a-08/api/cars?owner=${USER_URI}`,
      reviews: `/paw-2026a-08/api/reviews?recipient=${USER_URI}`,
    },
    ...overrides,
  };
}

/** The anonymized profile `GET /users/{id}` answers for a deleted account (200, never 404). */
const DELETED_USER = userDto({
  forename: 'Deleted',
  surname: 'user',
  deleted: true,
  links: {
    self: USER_URI,
    cars: `/paw-2026a-08/api/cars?owner=${USER_URI}`,
    reviews: `/paw-2026a-08/api/reviews?recipient=${USER_URI}`,
  },
});

function renderProfile() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter
        initialEntries={[{ pathname: '/usuarios/13', state: { userSelf: USER_URI } }]}
        future={{ v7_startTransition: true, v7_relativeSplatPath: true }}
      >
        <Routes>
          <Route path="/usuarios/:id" element={<PublicProfilePage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('PublicProfilePage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(fetchUserCars).mockResolvedValue({ data: [], page: {}, status: 204 });
    vi.mocked(getUserReviews).mockResolvedValue({ data: [], total: 0 });
  });

  it('testDeletedProfileShowsTheTranslatedNameAndTheDeletedNotice', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(DELETED_USER);

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent('Usuario eliminado');
    expect(screen.getByText('Esta cuenta fue eliminada.')).toBeInTheDocument();
  });

  it('testDeletedProfileNeverShowsThePlaceholderName', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(DELETED_USER);

    // 2.Act
    renderProfile();

    // 3.Assert
    await screen.findByRole('heading', { level: 1 });
    expect(screen.queryByText(/Deleted user/)).not.toBeInTheDocument();
  });

  it('testProfileShowsWhatTheUserWroteAboutThemselves', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(userDto({ about: 'Alquilo mi auto los fines de semana' }));

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByText('Alquilo mi auto los fines de semana')).toBeInTheDocument();
  });

  it.each([
    [1, '1 reseña'],
    [2, '2 reseñas'],
  ])('testRatedProfileCountsItsReviews %i', async (total, label) => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(userDto({ ratingAsOwner: 4 }));
    vi.mocked(getUserReviews).mockResolvedValue({ data: [], total });

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByText(label)).toBeInTheDocument();
  });

  it('testLiveProfileShowsItsNameWithoutTheDeletedNotice', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockResolvedValue(userDto({}));

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent('Ada Lovelace');
    expect(screen.queryByText('Esta cuenta fue eliminada.')).not.toBeInTheDocument();
  });

  it('testNotFoundApiErrorShowsNotFoundPage', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockRejectedValue(new ApiError(404));

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument();
  });

  it('testForbiddenApiErrorShowsForbiddenPage', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockRejectedValue(new ApiError(403));

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'No tenés permiso para ver esta página' })).toBeInTheDocument();
  });

  it('testNetworkErrorShowsRetryableErrorInsteadOfNotFound', async () => {
    // 1.Arrange
    vi.mocked(fetchUser).mockRejectedValue(new TypeError('Failed to fetch'));

    // 2.Act
    renderProfile();

    // 3.Assert
    expect(await screen.findByText('No se pudo conectar con el servidor.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
    expect(screen.queryByText('Usuario no encontrado.')).not.toBeInTheDocument();
  });
});
