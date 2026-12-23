import { sessionClient } from '../session/sessionStore';
import { getCollectionPath } from './apiDiscovery';
import { followAllPages, type ApiResponse } from './client';
import { MediaTypes } from './mediaTypes';

/** Every neighborhood, page after page: the pickers show the whole list. */
export function getAllNeighborhoods<T>(): Promise<ApiResponse<T[]>> {
  return followAllPages<T>(sessionClient, getCollectionPath('neighborhoods'), {
    accept: MediaTypes.neighborhoodList,
  });
}
