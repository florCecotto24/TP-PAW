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
  reservations?: string;
  reviews?: string;
  similar?: string;
  [rel: string]: string | undefined;
}

/** Car of a collection. */
export interface CarSummaryDto {
  /** Brand and model are null on a car whose model was rejected, and so is its type. */
  brandName: string | null;
  modelName: string | null;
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
  type: CarType | null;
  status: CarStatus;
  description?: string | null;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  brandName: string | null;
  modelName: string | null;
  hasInsurance?: boolean;
  createdAt: string;
  links: CarLinks;
}

/** Picture or video of a car. links.self serves the bytes. */
export interface PictureDto {
  displayOrder: number;
  kind: 'image' | 'video';
  contentType: string;
  links: Links & { car?: string };
}

/** Review. links: self, reservation, car, author, recipient, and image if it has one. */
export interface ReviewDto {
  rating?: number | null;
  comment?: string | null;
  madeByRider: boolean;
  createdAt: string;
  links: Links & {
    reservation?: string;
    car?: string;
    author?: string;
    recipient?: string;
    image?: string;
  };
}

/** Neighborhood of the search filter. */
export interface NeighborhoodDto {
  name: string;
  links: Links;
}
