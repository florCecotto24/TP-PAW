import { useState } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import type { ApiResponse } from '../../../api/client';
import { getCar, listMessagesLatestPage, type CarDetailView } from '../api';
import type { MessageDto, ReservationDto } from '../types';
import ReservationChatPanel from './ReservationChatPanel';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCar: vi.fn(),
  listMessagesLatestPage: vi.fn(),
}));

const CAR_URI = '/paw-2026a-08/api/cars/9';
const MESSAGES_URI = '/paw-2026a-08/api/reservations/96/messages';

const RESERVATION: ReservationDto = {
  startDate: '2099-04-01T13:00:00Z',
  endDate: '2099-04-05T13:00:00Z',
  status: 'accepted',
  totalPrice: 100,
  carReturned: false,
  paymentRefundRequired: false,
  createdAt: '2099-03-01T10:00:00Z',
  links: {
    self: '/paw-2026a-08/api/reservations/96',
    car: CAR_URI,
    rider: '/paw-2026a-08/api/users/5',
    owner: '/paw-2026a-08/api/users/7',
    messages: MESSAGES_URI,
  },
};

function ok<T>(data: T): ApiResponse<T> {
  return { data, status: 200, page: {}, location: null, headers: new Headers() } as ApiResponse<T>;
}

// jsdom has no matchMedia: the chat asks whether the viewport is below 576px.
function stubViewport(phone: boolean) {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: phone,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }));
}

function ChatOnPage() {
  const [expanded, setExpanded] = useState(false);
  return (
    <ReservationChatPanel
      reservation={RESERVATION}
      expanded={expanded}
      onExpandedChange={setExpanded}
      counterparty={{ name: 'Ana Pérez', forename: 'Ana', surname: 'Pérez' }}
    />
  );
}

async function renderChat() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <ChatOnPage />
    </QueryClientProvider>,
  );
  await act(async () => {});
}

async function openWithLauncher() {
  const launcher = screen.getByRole('button', { name: 'Ana Pérez' });
  launcher.focus();
  fireEvent.click(launcher);
  await act(async () => {});
}

describe('ReservationChatPanel on a phone', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    stubViewport(true);
    vi.mocked(listMessagesLatestPage).mockImplementation(async (uri) => {
      if (uri !== MESSAGES_URI) throw new Error(`unexpected ${uri}`);
      return ok<MessageDto[]>([]);
    });
    vi.mocked(getCar).mockImplementation(async (uri) => {
      if (uri !== CAR_URI) throw new Error(`unexpected ${uri}`);
      return ok({ brandName: 'Toyota', modelName: 'Corolla', links: { self: CAR_URI } } as CarDetailView);
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('testOpeningTheChatShowsAFullScreenDialogWithClose', async () => {
    // 1.Arrange
    await renderChat();

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    const dialog = screen.getByRole('dialog', { name: 'Chat con Ana' });
    expect(dialog).toHaveAttribute('aria-modal', 'true');
    expect(screen.getByRole('button', { name: i18n.t('common.close') })).toBeVisible();
  });

  it('testTheSheetSubtitleNamesTheReservationAndTheCar', async () => {
    // 1.Arrange
    await renderChat();

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    expect(await screen.findByText('Reserva #96 · Toyota Corolla')).toBeInTheDocument();
  });

  it('testClosingTheSheetReturnsFocusToTheButtonThatOpenedIt', async () => {
    // 1.Arrange
    await renderChat();
    await openWithLauncher();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('common.close') }));

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Ana Pérez' })).toHaveFocus();
  });

  it('testEscapeClosesTheSheet', async () => {
    // 1.Arrange
    await renderChat();
    await openWithLauncher();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Escape' });

    // 3.Assert
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('testTheOpenSheetKeepsThePageFromScrolling', async () => {
    // 1.Arrange
    await renderChat();

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    expect(document.documentElement).toHaveClass('reservation-chat-sheet-open');
  });
});

describe('ReservationChatPanel from 576px', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    stubViewport(false);
    vi.mocked(listMessagesLatestPage).mockImplementation(async (uri) => {
      if (uri !== MESSAGES_URI) throw new Error(`unexpected ${uri}`);
      return ok<MessageDto[]>([]);
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('testOpeningTheChatKeepsTheFloatingWindow', async () => {
    // 1.Arrange
    await renderChat();

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});
