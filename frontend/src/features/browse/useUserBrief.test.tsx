import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import { apiBasePath } from '../../api/uri';
import { useUserBrief } from './hooks';

const requestedUris: string[] = [];

vi.mock('../../session/sessionStore', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../session/sessionStore')>();
  return {
    ...actual,
    sessionClient: {
      ...actual.sessionClient,
      follow: async (uri: string) => {
        requestedUris.push(uri);
        const isUser8 = uri.endsWith('/users/8');
        const data = {
          forename: isUser8 ? 'Grace' : 'Ada',
          surname: isUser8 ? 'Hopper' : 'Lovelace',
          deleted: false,
          links: { self: uri },
        } as unknown as UserDto;
        return { data, page: {}, status: 200, headers: new Headers() };
      },
    },
  };
});

function AuthorName({ link }: { link: string }) {
  const query = useUserBrief(link);
  if (!query.data) return <span>loading</span>;
  return (
    <span data-testid="author">
      {query.data.forename} {query.data.surname}
    </span>
  );
}

describe('useUserBrief', () => {
  beforeEach(() => {
    requestedUris.length = 0;
  });

  afterEach(() => {
    cleanup();
  });

  it('testMultipleReviewsBySameAuthorFetchUserOnceEvenAcrossAbsoluteAndRelativeUris', async () => {
    // 1.Arrange
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const links = [
      '/users/7',
      '/api/users/7',
      `http://localhost${apiBasePath()}/users/7`,
    ];

    // 2.Act
    render(
      <QueryClientProvider client={queryClient}>
        {links.map((link) => (
          <AuthorName key={link} link={link} />
        ))}
      </QueryClientProvider>,
    );

    // 3.Assert
    const authors = await screen.findAllByTestId('author');
    expect(authors).toHaveLength(3);
    authors.forEach((node) => expect(node).toHaveTextContent('Ada Lovelace'));
    expect(requestedUris).toHaveLength(1);
  });

  it('testDifferentAuthorsEachTriggerTheirOwnRequest', async () => {
    // 1.Arrange
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    // 2.Act
    render(
      <QueryClientProvider client={queryClient}>
        <AuthorName link="/users/7" />
        <AuthorName link="/users/8" />
      </QueryClientProvider>,
    );

    // 3.Assert
    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument();
    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument();
    expect(requestedUris).toHaveLength(2);
  });
});
