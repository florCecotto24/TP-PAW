import type { ApiResponse } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';

export interface PriceMarketInsightDto {
  minPrice: number;
  maxPrice: number;
  averagePrice: number;
  sampleCount: number;
}

/** The car's `price-insight` link already names the car to leave out of the comparison. */
export function fetchPriceMarketInsight(
  priceInsightLink: string,
): Promise<ApiResponse<PriceMarketInsightDto | undefined>> {
  return sessionClient.follow(priceInsightLink, { accept: MediaTypes.priceMarketInsight });
}
