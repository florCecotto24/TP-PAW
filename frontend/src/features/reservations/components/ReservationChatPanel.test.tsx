import { useState } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, renderHook, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import { ApiError, type ApiResponse } from '../../../api/client';
import {
  getCar,
  getReservation,
  listMessages,
  listMessagesLatestPage,
  markMessageSeen,
  type CarDetailView,
} from '../api';
import { sendChatMessage } from '../chatUpload';
import { useSessionStore } from '../../../session/sessionStore';
import { useOverdueRefundReservation } from '../hooks/useOverdueRefundReservation';
import type { MessageDto, ReservationDto } from '../types';
import ReservationChatPanel from './ReservationChatPanel';

vi.mock('../api', async (importOriginal) => {
  const listMessages = vi.fn();
  return {
    ...(await importOriginal<typeof import('../api')>()),
    getCar: vi.fn(),
    getReservation: vi.fn(),
    listMessages,
    listMessagesLatestPage: vi.fn(),
    markMessageSeen: vi.fn(),
    // The poll reads through listMessages; these threads never fill a batch, so there is no next link to follow.
    pollMessagesAfter: async (uri: string, after?: string) =>
      ((await listMessages(uri, { after })) as ApiResponse<MessageDto[]>).data ?? [],
  };
});

vi.mock('../chatUpload', () => ({ sendChatMessage: vi.fn() }));

const CAR_URI = '/paw-2026a-08/api/cars/9';
const RESERVATION_URI = '/paw-2026a-08/api/reservations/96';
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
    self: RESERVATION_URI,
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

function stubViewportThatWidens(): () => void {
  let phone = true;
  const listeners = new Set<() => void>();
  vi.stubGlobal('matchMedia', (query: string) => ({
    get matches() {
      return phone;
    },
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: (_type: string, listener: () => void) => listeners.add(listener),
    removeEventListener: (_type: string, listener: () => void) => listeners.delete(listener),
    dispatchEvent: () => false,
  }));
  return () => {
    phone = false;
    listeners.forEach((listener) => listener());
  };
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

function newQueryClient() {
  return new QueryClient({ defaultOptions: { queries: { retry: false } } });
}

async function renderChat(queryClient = newQueryClient()) {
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

  it('testTheSheetNamesTheCarAlreadyLoadedForTheReservation', async () => {
    // 1.Arrange — the overdue banner loads the car first; afterwards the car no longer answers
    const queryClient = newQueryClient();
    vi.mocked(getReservation).mockImplementation(async (uri) => {
      if (uri !== RESERVATION_URI) throw new Error(`unexpected ${uri}`);
      return ok(RESERVATION);
    });
    const banner = renderHook(() => useOverdueRefundReservation(RESERVATION_URI), {
      wrapper: ({ children }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>,
    });
    await waitFor(() => expect(banner.result.current).not.toBeNull());
    vi.mocked(getCar).mockRejectedValue(new ApiError(503));
    await renderChat(queryClient);

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    expect(screen.getByText('Reserva #96 · Toyota Corolla')).toBeInTheDocument();
  });

  it('testTabOnTheLastControlOfTheSheetGoesBackToClose', async () => {
    // 1.Arrange
    await renderChat();
    await openWithLauncher();
    screen.getByRole('button', { name: i18n.t('res.chat.send') }).focus();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab' });

    // 3.Assert
    expect(screen.getByRole('button', { name: i18n.t('common.close') })).toHaveFocus();
  });

  it('testShiftTabOnCloseGoesToTheLastControlOfTheSheet', async () => {
    // 1.Arrange
    await renderChat();
    await openWithLauncher();
    screen.getByRole('button', { name: i18n.t('common.close') }).focus();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true });

    // 3.Assert
    expect(screen.getByRole('button', { name: i18n.t('res.chat.send') })).toHaveFocus();
  });

  it('testWideningPastThePhoneMovesFocusIntoTheFloatingChat', async () => {
    // 1.Arrange
    const widen = stubViewportThatWidens();
    await renderChat();
    await openWithLauncher();

    // 2.Act
    act(() => widen());

    // 3.Assert
    expect(screen.getByRole('textbox', { name: i18n.t('res.chat.message') })).toHaveFocus();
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

  it('testAHistoryThatFailsToLoadIsNotShownAsEmpty', async () => {
    // 1.Arrange
    vi.mocked(listMessagesLatestPage).mockRejectedValue(new ApiError(503));
    await renderChat();

    // 2.Act
    await openWithLauncher();

    // 3.Assert
    expect(screen.getByRole('alert')).toHaveTextContent(i18n.t('res.chat.loadError'));
    expect(screen.queryByText(i18n.t('res.chat.empty'))).not.toBeInTheDocument();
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

describe('ReservationChatPanel polling', () => {
  const ME = '/paw-2026a-08/api/users/7';
  const OTHER = '/paw-2026a-08/api/users/5';
  let thread: MessageDto[];
  let holdLatestPage: Promise<void> | null;

  function message(id: number, sender: string, seen: boolean): MessageDto {
    return {
      body: `mensaje ${id}`,
      seen,
      createdAt: '2099-03-02T10:00:00Z',
      links: { self: `${MESSAGES_URI}/${id}`, sender },
    } as unknown as MessageDto;
  }

  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.useFakeTimers();
    stubViewport(false);
    useSessionStore.setState({ currentUserUri: ME });
    thread = [message(1, ME, false)];
    holdLatestPage = null;
    vi.mocked(listMessagesLatestPage).mockImplementation(async (uri) => {
      if (uri !== MESSAGES_URI) throw new Error(`unexpected ${uri}`);
      if (holdLatestPage) await holdLatestPage;
      return ok(thread.map((m) => ({ ...m })));
    });
    vi.mocked(listMessages).mockImplementation(async (uri, opts) => {
      const cursor = thread.findIndex((m) => m.links.self === opts?.after);
      if (uri !== MESSAGES_URI || cursor < 0) throw new Error(`unexpected ${uri} ${opts?.after}`);
      return ok(thread.slice(cursor + 1).map((m) => ({ ...m })));
    });
    vi.mocked(markMessageSeen).mockImplementation(async (self) => {
      const target = thread.find((m) => m.links.self === self && m.links.sender === OTHER);
      if (!target) throw new Error(`unexpected ${self}`);
      target.seen = true;
    });
  });

  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testAMessageThatArrivesWithTheSeenTicksIsMarkedSeen', async () => {
    // 1.Arrange — the chat is open (only then is it read); the reply lands between the two reads of one poll:
    // after the "after" read, before the latest page
    await renderChat();
    await openWithLauncher();
    let releaseLatestPage = () => {};
    holdLatestPage = new Promise((resolve) => {
      releaseLatestPage = resolve;
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });
    thread[0].seen = true;
    thread.push(message(2, OTHER, false));
    await act(async () => {
      releaseLatestPage();
    });

    // 2.Act
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });

    // 3.Assert
    expect(thread[1].seen).toBe(true);
  });
});

describe('ReservationChatPanel thread and composer', () => {
  const ME = '/paw-2026a-08/api/users/7';
  const OTHER = '/paw-2026a-08/api/users/5';
  const LOG_HEIGHT = 400;
  const originalScrollHeight = Object.getOwnPropertyDescriptor(Element.prototype, 'scrollHeight')!;
  const originalClientHeight = Object.getOwnPropertyDescriptor(Element.prototype, 'clientHeight')!;
  const originalScrollTop = Object.getOwnPropertyDescriptor(Element.prototype, 'scrollTop')!;
  let thread: MessageDto[];
  let threadHeight: number;
  let composerTextHeight: number;
  let layoutChanged: () => void;

  function message(id: number, sender: string, body = `mensaje ${id}`): MessageDto {
    return {
      body,
      seen: true,
      createdAt: '2099-03-02T10:00:00Z',
      links: { self: `${MESSAGES_URI}/${id}`, sender },
    } as unknown as MessageDto;
  }

  function hiddenBelow(): number {
    return threadHeight - LOG_HEIGHT - screen.getByRole('log').scrollTop;
  }

  function readFrom(scrollTop: number) {
    const log = screen.getByRole('log');
    log.scrollTop = scrollTop;
    fireEvent.scroll(log);
  }

  function composer(): HTMLTextAreaElement {
    return screen.getByRole('textbox', { name: i18n.t('res.chat.message') });
  }

  async function nextFrame() {
    await act(async () => {
      await vi.advanceTimersByTimeAsync(50);
    });
  }

  async function send(text: string) {
    fireEvent.change(composer(), { target: { value: text } });
    const button = screen.getByRole('button', { name: i18n.t('res.chat.send') });
    button.focus();
    await act(async () => {
      fireEvent.click(button);
    });
    await nextFrame();
  }

  async function nextPoll() {
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });
    await nextFrame();
  }

  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(async () => {
    vi.useFakeTimers();
    stubViewport(false);
    useSessionStore.setState({ currentUserUri: ME });
    thread = [message(1, OTHER), message(2, OTHER)];
    threadHeight = 1000;
    composerTextHeight = 38;
    const observers = new Set<() => void>();
    layoutChanged = () => act(() => observers.forEach((notify) => notify()));
    vi.stubGlobal(
      'ResizeObserver',
      class {
        private readonly notify: () => void;
        constructor(callback: () => void) {
          this.notify = callback;
        }
        observe() {
          observers.add(this.notify);
        }
        unobserve() {}
        disconnect() {
          observers.delete(this.notify);
        }
      },
    );
    // jsdom has no layout
    Object.defineProperty(Element.prototype, 'scrollHeight', {
      configurable: true,
      get(this: Element) {
        return this.tagName === 'TEXTAREA' ? composerTextHeight : threadHeight;
      },
    });
    Object.defineProperty(Element.prototype, 'clientHeight', { configurable: true, get: () => LOG_HEIGHT });
    let scrollTop = 0;
    Object.defineProperty(Element.prototype, 'scrollTop', {
      configurable: true,
      get: () => scrollTop,
      set: (top: number) => {
        scrollTop = Math.max(0, Math.min(top, threadHeight - LOG_HEIGHT));
      },
    });
    vi.mocked(listMessagesLatestPage).mockImplementation(async (uri) => {
      if (uri !== MESSAGES_URI) throw new Error(`unexpected ${uri}`);
      return ok([...thread]);
    });
    vi.mocked(listMessages).mockImplementation(async (uri, opts) => {
      const cursor = thread.findIndex((m) => m.links.self === opts?.after);
      if (uri !== MESSAGES_URI || cursor < 0) throw new Error(`unexpected ${uri} ${opts?.after}`);
      return ok(thread.slice(cursor + 1));
    });
    vi.mocked(sendChatMessage).mockImplementation(async (uri, body, file) => {
      if (uri !== MESSAGES_URI || file) throw new Error(`unexpected ${uri}`);
      const sent = message(thread.length + 1, ME, body);
      thread.push(sent);
      threadHeight += 200;
      return ok(sent);
    });
    await renderChat();
    await openWithLauncher();
    await nextFrame();
  });

  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    Object.defineProperty(Element.prototype, 'scrollHeight', originalScrollHeight);
    Object.defineProperty(Element.prototype, 'clientHeight', originalClientHeight);
    Object.defineProperty(Element.prototype, 'scrollTop', originalScrollTop);
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testAPhotoThatLoadsAfterOpeningLeavesTheLastMessageInView', () => {
    // 1.Arrange
    threadHeight = 1400;

    // 2.Act
    layoutChanged();

    // 3.Assert
    expect(hiddenBelow()).toBe(0);
  });

  it('testAPhotoThatLoadsWhileReadingAboveLeavesTheReaderInPlace', () => {
    // 1.Arrange
    readFrom(100);
    threadHeight = 1400;

    // 2.Act
    layoutChanged();

    // 3.Assert
    expect(screen.getByRole('log').scrollTop).toBe(100);
  });

  it('testAScrollMovedByTheComposerWhileAPhotoLoadsKeepsTheLastMessageInView', () => {
    // 1.Arrange
    threadHeight = 1400;
    readFrom(594);

    // 2.Act
    layoutChanged();

    // 3.Assert
    expect(hiddenBelow()).toBe(0);
  });

  it('testScrollingTheThreadShowsTheDayBeingRead', () => {
    // 1.Arrange
    const log = screen.getByRole('log');
    log.getBoundingClientRect = () => new DOMRect(0, 100, 300, LOG_HEIGHT);
    log.querySelector('.reservation-chat__day-separator')!.getBoundingClientRect = () => new DOMRect(0, 0, 300, 20);

    // 2.Act
    readFrom(100);

    // 3.Assert
    const bar = log.querySelector('.reservation-chat-day-bar');
    expect(bar).toHaveClass('reservation-chat-day-bar--scrolling');
    expect(bar).toHaveTextContent(log.querySelector('.reservation-chat__day-separator')!.textContent!.trim());
  });

  it('testAReceivedMessageLeavesTheReaderAboveInPlace', async () => {
    // 1.Arrange
    readFrom(100);
    thread.push(message(3, OTHER));
    threadHeight = 1200;

    // 2.Act
    await nextPoll();

    // 3.Assert
    expect(screen.getByText('mensaje 3')).toBeInTheDocument();
    expect(screen.getByRole('log').scrollTop).toBe(100);
  });

  it('testAReceivedMessageIsInViewForWhoIsAtTheEnd', async () => {
    // 1.Arrange
    readFrom(600);
    thread.push(message(3, OTHER));
    threadHeight = 1200;

    // 2.Act
    await nextPoll();

    // 3.Assert
    expect(hiddenBelow()).toBe(0);
  });

  it('testAnOwnMessageBringsTheReaderAboveToTheEnd', async () => {
    // 1.Arrange
    readFrom(100);

    // 2.Act
    await send('Llego 10:15');

    // 3.Assert
    expect(hiddenBelow()).toBe(0);
  });

  it('testSendingLeavesTheFocusInTheField', async () => {
    // 1.Arrange / 2.Act
    await send('Llego 10:15');

    // 3.Assert
    expect(composer()).toHaveFocus();
  });

  it('testAFailedSendKeepsWhatWasTypedMeanwhile', async () => {
    // 1.Arrange
    let failSend = () => {};
    vi.mocked(sendChatMessage).mockImplementation(
      () =>
        new Promise((_resolve, reject) => {
          failSend = () => reject(new ApiError(500));
        }),
    );
    await send('Llego 10:15');
    fireEvent.change(composer(), { target: { value: 'en taxi' } });

    // 2.Act
    await act(async () => failSend());

    // 3.Assert
    expect(composer()).toHaveValue('Llego 10:15\nen taxi');
  });

  it('testTheFieldGrowsWithTheText', () => {
    // 1.Arrange
    composerTextHeight = 86;

    // 2.Act
    fireEvent.change(composer(), { target: { value: 'uno\ndos\ntres' } });

    // 3.Assert
    expect(parseFloat(composer().style.height)).toBeGreaterThanOrEqual(86);
  });

  it('testTheFieldShrinksBackAfterSending', async () => {
    // 1.Arrange
    composerTextHeight = 86;

    // 2.Act
    await send('uno\ndos\ntres');

    // 3.Assert
    expect(composer().style.height).toBe('');
  });

  it('testTheFileInputIsNotAStopForTheKeyboard', () => {
    // 1.Arrange / 2.Act — the panel beforeEach renders

    // 3.Assert
    expect(document.querySelector('input[type="file"]')).not.toBeVisible();
  });
});
