import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { useApiDiscoveryStore } from './apiDiscovery';
import {
  canonicalItemUri,
  resolveResourceUri,
  sanitizeResourceSelfParam,
} from './resourceUri';

describe('resourceUri', () => {
  beforeEach(() => {
    useApiDiscoveryStore.setState({
      index: {
        links: { self: '/' },
        resources: {
          cars: { href: '/cars', itemTemplate: '/cars/{id}' },
          reservations: { href: '/reservations', itemTemplate: '/reservations/{id}' },
        },
      },
      ready: true,
    });
  });

  afterEach(() => {
    useApiDiscoveryStore.setState({ index: null, ready: false });
  });

  it('testResolveResourceUriPrefersStateOverRouteId', () => {
    // 1.Arrange
    const stateSelf = '/cars/99';
    // 2.Act
    const resolved = resolveResourceUri({
      stateUri: stateSelf,
      querySelf: '/cars/1',
      routeId: '1',
      collection: 'cars',
    });
    // 3.Assert
    expect(resolved).toBe(stateSelf);
  });

  it('testResolveResourceUriPrefersQuerySelfOverItemTemplate', () => {
    // 1.Arrange / 2.Act
    const resolved = resolveResourceUri({
      querySelf: '/cars/42',
      routeId: '42',
      collection: 'cars',
    });
    // 3.Assert
    expect(resolved).toBe('/cars/42');
  });

  it('testResolveResourceUriExpandsDiscoveredItemTemplate', () => {
    // 1.Arrange
    const id = '42';
    // 2.Act
    const resolved = resolveResourceUri({
      routeId: id,
      collection: 'reservations',
    });
    // 3.Assert
    expect(resolved).toBe('/reservations/42');
  });

  it.each(['/users/1', '/cars/99', 'javascript:alert(1)'])('testSanitizeResourceSelfParamRejects_%s', (self) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sanitizeResourceSelfParam(self, 'cars', '1')).toBeNull();
  });

  it('testSanitizeResourceSelfParamKeepsTheUrnOfTheRouteItem', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sanitizeResourceSelfParam('/cars/7', 'cars', '7')).toBe('/cars/7');
  });

  it('testCanonicalItemUriEncodesTemplateIdentifier', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(canonicalItemUri('cars', '7/a')).toBe('/cars/7%2Fa');
  });

  it('testCanonicalItemUriFailsWithoutPublishedTemplate', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ index: null });
    // 2.Act / 3.Assert
    expect(() => canonicalItemUri('cars', '7')).toThrow('missingItemTemplate');
  });
});
