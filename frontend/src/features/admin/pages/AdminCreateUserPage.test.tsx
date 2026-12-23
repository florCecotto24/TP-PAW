import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import { MediaTypes } from '../../../api/mediaTypes';
import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import AdminCreateUserPage from './AdminCreateUserPage';

vi.mock('../../../session/sessionStore', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../session/sessionStore')>()),
  sessionClient: { post: vi.fn() },
}));

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

/** What the API answers: the public user, which carries no email. */
const PUBLIC_USER = { forename: 'Ada', surname: 'Lovelace', links: { self: '/users/21' } };

function renderForm() {
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AdminCreateUserPage />
    </MemoryRouter>,
  );
}

function fillAndSubmit() {
  renderForm();
  fireEvent.change(screen.getByLabelText('Nombre'), { target: { value: 'Ada' } });
  fireEvent.change(screen.getByLabelText('Apellido'), { target: { value: 'Lovelace' } });
  fireEvent.change(screen.getByLabelText('Correo electrónico'), {
    target: { value: 'ada@example.com' },
  });
  fireEvent.click(screen.getByRole('button', { name: 'Crear admin' }));
}

describe('AdminCreateUserPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(sessionClient.post).mockReset();
    vi.mocked(sessionClient.post).mockImplementation((async (path: string, body: unknown, opts: unknown) =>
      path === '/users'
      && JSON.stringify(body) === JSON.stringify({ forename: 'Ada', surname: 'Lovelace', email: 'ada@example.com', role: 'admin' })
      && JSON.stringify(opts) === JSON.stringify({ accept: MediaTypes.user, contentType: MediaTypes.userCreate })
        ? { data: PUBLIC_USER, status: 201, page: {}, location: '/users/21', headers: new Headers() }
        : Promise.reject(new Error('unexpected post'))) as never);
  });

  it('testSubmitCreatesTheAdminAndReportsSuccess', async () => {
    // 1.Arrange — the stub only answers the admin-role post with the user type

    // 2.Act
    fillAndSubmit();

    // 3.Assert
    expect(await screen.findByRole('status')).toBeInTheDocument();
  });

  it('testSuccessNamesTheEmailThatWasTyped', async () => {
    // 1.Arrange — the answer of beforeEach has no email

    // 2.Act
    fillAndSubmit();

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent('ada@example.com');
  });

  it('testAFieldErrorIsShownInTheForm', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.post).mockRejectedValue(
      new ApiError(400, {
        status: 400,
        code: 'validation',
        message: 'Validation failed',
        errors: [{ field: 'email', message: 'Ingresá un correo válido.' }],
      } as never),
    );

    // 2.Act
    fillAndSubmit();

    // 3.Assert
    expect(await screen.findByText('Ingresá un correo válido.')).toBeInTheDocument();
  });

  it('testATakenEmailIsReported', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.post).mockRejectedValue(
      new ApiError(409, { status: 409, code: 'user.email.alreadyExists', message: 'Taken' }),
    );

    // 2.Act
    fillAndSubmit();

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Ese correo electrónico ya está registrado.',
    );
  });

  it('testSubmittingEmptyMarksAllThreeFieldsAsMissing', () => {
    // 1.Arrange
    renderForm();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Crear admin' }));

    // 3.Assert
    expect(screen.getByText('Ingresá el nombre.')).toBeInTheDocument();
    expect(screen.getByText('Ingresá el apellido.')).toBeInTheDocument();
    expect(screen.getByText('Ingresá el correo electrónico.')).toBeInTheDocument();
  });

  it('testSubmittingEmptyReportsNoSuccess', () => {
    // 1.Arrange
    renderForm();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Crear admin' }));

    // 3.Assert
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('testSubmittingEmptyFocusesTheFirstField', () => {
    // 1.Arrange
    renderForm();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Crear admin' }));

    // 3.Assert
    expect(document.activeElement).toBe(screen.getByLabelText('Nombre'));
  });
});
