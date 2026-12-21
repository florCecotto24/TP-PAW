import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import RegisterPage from './RegisterPage';

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/register']}>
      <RegisterPage />
    </MemoryRouter>,
  );
}

describe('RegisterPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('testSubmittingAnEmptyFormMarksEveryFieldAndDoesNotCallTheApi', () => {
    // 1.Arrange
    const fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Registrarse' }));

    // 3.Assert
    for (const label of ['Nombre', 'Apellido', 'Email', 'Contraseña', 'Confirmar contraseña']) {
      expect(screen.getByLabelText(label, { selector: 'input' }).className).toContain('is-invalid');
    }
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('testTheFirstInvalidFieldTakesTheFocus', () => {
    // 1.Arrange
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Registrarse' }));

    // 3.Assert
    expect(document.activeElement).toBe(screen.getByLabelText('Nombre'));
  });

  it('testAnEmailWithoutAnAtSignIsMarkedWithTheEmailMessage', () => {
    // 1.Arrange
    renderPage();
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada.example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Registrarse' }));

    // 3.Assert
    expect(screen.getByText('Ingresá un email válido.')).toBeTruthy();
  });
});
