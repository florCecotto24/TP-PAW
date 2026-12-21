import { useEffect } from 'react';
import { useSearchParams } from 'react-router-dom';
import { PAGE_PARAM, withPageIndex } from '../../../api/pageParam';

export interface ClampedPageOptions {
  /** Page in the URL, 0-based. */
  pageIndex: number;
  totalPages: number;
  /** True once the data for this page has loaded without error. */
  ready: boolean;
  pageParam?: string;
}

/**
 * When the data has loaded and the URL's page is past the last one, replaces the URL with the last
 * page. `replace`: it corrects a URL the user typed or shared, it is not a step of theirs to undo.
 */
export function useClampedPage({ pageIndex, totalPages, ready, pageParam = PAGE_PARAM }: ClampedPageOptions): void {
  const [searchParams, setSearchParams] = useSearchParams();

  useEffect(() => {
    if (!ready) return;
    const last = Math.max(0, totalPages - 1);
    if (pageIndex > last) {
      setSearchParams(withPageIndex(searchParams, last, pageParam), { replace: true });
    }
  }, [ready, totalPages, pageIndex, pageParam, searchParams, setSearchParams]);
}
