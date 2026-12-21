import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import { ApiError } from '../../../api/client';
import i18n from '../../../i18n';
import ApiErrorView from './ApiErrorView';

function renderView(props: Parameters<typeof ApiErrorView>[0]) {
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <ApiErrorView {...props} />
    </MemoryRouter>,
  );
}

describe('ApiErrorView', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testRendersNotFoundViewFor404ApiError', () => {
    // 1.Arrange
    const error = new ApiError(404);

    // 2.Act
    renderView({ error });

    // 3.Assert
    expect(screen.getByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument();
  });

  it('testRendersForbiddenViewFor403ApiError', () => {
    // 1.Arrange
    const error = new ApiError(403);

    // 2.Act
    renderView({ error });

    // 3.Assert
    expect(screen.getByRole('heading', { name: 'No tenés permiso para ver esta página' })).toBeInTheDocument();
  });

  it('testRendersGenericErrorWithRetryButtonForServerError', () => {
    // 1.Arrange
    let retried = false;
    const error = new ApiError(500);

    // 2.Act
    renderView({ error, onRetry: () => { retried = true; } });
    fireEvent.click(screen.getByRole('button', { name: 'Reintentar' }));

    // 3.Assert
    expect(screen.getByRole('heading', { name: 'No pudimos cargar esta página' })).toBeInTheDocument();
    expect(screen.getByText('Ocurrió un error. Intentá de nuevo.')).toBeInTheDocument();
    expect(retried).toBe(true);
  });

  it('testRendersNetworkErrorMessageForNonApiError', () => {
    // 1.Arrange
    const error = new TypeError('Failed to fetch');

    // 2.Act
    renderView({ error });

    // 3.Assert
    expect(screen.getByText('No se pudo conectar con el servidor.')).toBeInTheDocument();
  });
});
