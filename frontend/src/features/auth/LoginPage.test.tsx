import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it } from 'vitest';

import LoginPage from './LoginPage';
import { useSessionStore } from '../../session/sessionStore';

describe('LoginPage', () => {
  afterEach(() => {
    useSessionStore.setState({ status: 'anonymous' });
  });

  it('testAnAuthenticatedSessionGoesBackToWhereItCameFrom', async () => {
    // 1.Arrange — RequireAuth sent us here, then the session came back (re-login after a password change)
    useSessionStore.setState({ status: 'authenticated' });

    // 2.Act
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { from: '/profile' } }]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/profile" element={<p>profile screen</p>} />
        </Routes>
      </MemoryRouter>,
    );

    // 3.Assert
    expect(await screen.findByText('profile screen')).toBeTruthy();
  });
});
