import { describe, expect, it } from 'vitest';
import { riderFiltersToApiQuery } from './useRiderReservationsPage';

describe('riderFiltersToApiQuery', () => {
  it('testRiderStatusesAreSentAsStatus', () => {
    // 1.Arrange
    const filters = { riderStatus: ['pending' as const, 'accepted' as const] };

    // 2.Act
    const query = riderFiltersToApiQuery(filters, 0);

    // 3.Assert
    expect(query.status).toEqual(['pending', 'accepted']);
  });

  it('testThePageIndexIsSentOneBased', () => {
    // 1.Arrange
    const filters = {};

    // 2.Act
    const query = riderFiltersToApiQuery(filters, 2);

    // 3.Assert
    expect(query.page).toBe(3);
  });

  it('testNoPageSizeIsSentSoTheApiDefaultApplies', () => {
    // 1.Arrange
    const filters = {};

    // 2.Act
    const query = riderFiltersToApiQuery(filters, 0);

    // 3.Assert
    expect(query.pageSize).toBeUndefined();
  });
});
