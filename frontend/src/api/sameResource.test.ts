import { describe, expect, it } from 'vitest';

import { apiBasePath, hrefToRelativeApiPath, sameResource } from './uri';

describe('sameResource', () => {
  it('testAnAbsoluteAndARelativeUriOfTheSameResourceMatch', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sameResource(`http://localhost${apiBasePath()}/users/5`, '/users/5')).toBe(true);
  });

  it('testSameResourceIgnoresQueryStringsAndTrailingSlashes', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sameResource('/users/5/', `http://localhost${apiBasePath()}/users/5?foo=1`)).toBe(true);
  });

  it('testHrefToRelativeApiPathStripsQueryHashAndTrailingSlash', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(hrefToRelativeApiPath('/api/neighborhoods/9/?x=1#section')).toBe('/neighborhoods/9');
  });

  it('testDifferentResourcesDoNotMatch', () => {
    // 1.Arrange / 2.Act / 3.Assert — same trailing id, other collection
    expect(sameResource('/users/5', '/cars/5')).toBe(false);
  });

  it.each([
    [null, null],
    ['/users/5', undefined],
  ])('testAMissingUriNeverMatches_%s_%s', (a, b) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sameResource(a, b)).toBe(false);
  });
});
