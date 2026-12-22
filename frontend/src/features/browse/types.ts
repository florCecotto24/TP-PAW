// Types of the browse feature, from openapi.yaml.

import type { Links } from '../../api/types';
import type { PriceMarketPosition } from '../../components/ryden/car/CarCard';

// --- Domain enums -------------------------------------------------------------
export type CarType =
  | 'sedan'
  | 'hatchback'
  | 'suv'
  | 'coupe'
  | 'convertible'
  | 'wagon'
  | 'van'
  | 'pickup';

export type Powertrain = 'gasoline' | 'diesel' | 'electric' | 'hybrid' | 'cng';

export type Transmission = 'manual' | 'automatic' | 'semi_automatic';

export type CarStatus =
  | 'active'
  | 'paused'
  | 'admin_paused'
  | 'lack_doc'
  | 'unavailable'
  | 'deactivated';

export type CarSort = 'price_asc' | 'price_desc' | 'rating_desc' | 'recent' | 'name';

export const CAR_TYPES: readonly CarType[] = [
  'sedan',
  'hatchback',
  'suv',
  'coupe',
  'convertible',
  'wagon',
  'van',
  'pickup',
];

export const POWERTRAINS: readonly Powertrain[] = ['gasoline', 'diesel', 'electric', 'hybrid', 'cng'];

export const TRANSMISSIONS: readonly Transmission[] = ['manual', 'automatic', 'semi_automatic'];

export const CAR_SORTS: readonly CarSort[] = [
  'recent',
  'price_asc',
  'price_desc',
  'rating_desc',
  'name',
];

/** Links of a car. Only `self` is always there: each representation has its own. */
export interface CarLinks {
  self: string;
  owner?: string;
  model?: string;
  brand?: string;
  'price-insight'?: string;
  pictures?: string;
  cover?: string;
  availabilities?: string;
  'bookable-segments'?: string;
  insurance?: string;
  earnings?: string;
  reviews?: string;
  similar?: string;
  [rel: string]: string | undefined;
}

/** Car of a collection. */
export interface CarSummaryDto {
  brandName: string;
  modelName: string;
  year?: number | null;
  status: CarStatus;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  dayPrice?: number | null;
  priceMarketPosition?: PriceMarketPosition | null;
  links: CarLinks;
}

/** Full representation of a car. */
export interface CarDto {
  year?: number | null;
  powertrain: Powertrain;
  transmission: Transmission;
  type: CarType;
  status: CarStatus;
  description?: string | null;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  brandName: string;
  modelName: string;
  hasInsurance?: boolean;
  createdAt: string;
  links: CarLinks;
}

/** Availability period. links: self, car, neighborhood. */
export interface AvailabilityDto {
  startDate: string;
  endDate: string;
  dayPrice: number;
  startPointStreet: string;
  checkInTime: string;
  checkOutTime: string;
  kind: 'offered' | 'withdrawn';
  /** Month projections may omit `self`; persisted rows include it. */
  links: { self?: string; car?: string; neighborhood?: string; [rel: string]: string | undefined };
}

/** Picture or video of a car. links.self serves the bytes. */
export interface PictureDto {
  displayOrder: number;
  kind: 'image' | 'video';
  contentType: string;
  links: Links & { car?: string };
}

/** Review. links: self, reservation, car, author, and image if it has one. */
export interface ReviewDto {
  rating?: number | null;
  comment?: string | null;
  madeByRider: boolean;
  createdAt: string;
  links: Links & {
    reservation?: string;
    car?: string;
    author?: string;
    image?: string;
  };
}

/** Neighborhood of the search filter. */
export interface NeighborhoodDto {
  name: string;
  links: Links;
}
