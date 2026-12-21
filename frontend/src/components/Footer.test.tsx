import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it } from 'vitest';

import i18n from '../i18n';
import Footer from './Footer';
import { useSessionStore } from '../session/sessionStore';

describe('Footer', () => {
  beforeEach(async () => {
    await i18n.changeLanguage('es');
    act(() => useSessionStore.setState({ status: 'anonymous', currentUser: null }));
  });

  it('testSwitchLanguageChangesLocale', async () => {
    // 1.Arrange
    render(
      <MemoryRouter>
        <Footer />
      </MemoryRouter>,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'English' }));

    // 3.Assert
    await screen.findByRole('button', { name: 'Español' });
    expect(i18n.language).toBe('en');
  });
});
