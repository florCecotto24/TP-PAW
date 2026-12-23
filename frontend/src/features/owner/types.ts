// Types of the owner feature, from openapi.yaml.

import type { Links } from '../../api/types';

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

/** The statuses the owner can pause, plus the paused one they can resume. */
export const TOGGLEABLE_STATUSES: readonly CarStatus[] = ['active', 'lack_doc', 'unavailable', 'paused'];

/**
 * Maps each car status to a Bootstrap badge class (active=success, paused/lack_doc=warning,
 * admin_paused=danger). Shared by MyCarsPage and OwnerCarDetailPage so the classes stay in sync.
 */
export const STATUS_BADGE: Record<CarStatus, string> = {
  active: 'text-bg-success',
  paused: 'text-bg-warning',
  lack_doc: 'text-bg-warning',
  admin_paused: 'text-bg-danger',
  unavailable: 'text-bg-secondary',
  deactivated: 'text-bg-secondary',
};

/** Car of a collection. */
export interface CarSummaryDto {
  /** Null, like the model, once an admin rejected them. */
  brandName: string | null;
  modelName: string | null;
  year?: number | null;
  status: CarStatus;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  dayPrice?: number | null;
  links: Links;
}

/** Full car. `links`: self, owner, model, brand, price-insight, cover, pictures, availabilities, bookable-segments, insurance, earnings, reservations, reviews, similar. */
export interface CarDto {
  plate: string;
  year?: number | null;
  powertrain: Powertrain;
  transmission: Transmission;
  /** Null without a model. */
  type: CarType | null;
  status: CarStatus;
  description?: string | null;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  /** Null, like the model, once an admin rejected them. */
  brandName: string | null;
  modelName: string | null;
  hasInsurance?: boolean;
  createdAt: string;
  links: Links & {
    'price-insight'?: string;
    cover?: string;
    pictures?: string;
    availabilities: string;
    'bookable-segments'?: string;
    insurance?: string;
    earnings?: string;
    reservations?: string;
    reviews?: string;
    similar?: string;
    model?: string;
    brand?: string;
  };
}

/** Body of POST /cars, or its `car` part. */
export interface CarCreateDto {
  plate: string;
  year?: number;
  powertrain: Powertrain;
  transmission: Transmission;
  description?: string;
  minimumRentalDays?: number;
  // Either the names (created when missing) or the URN of a model.
  brandName?: string;
  modelName?: string;
  type?: CarType;
  modelUri?: string;
}

/** Body of PATCH /cars/{id}. */
export interface CarPatchDto {
  /** Only for a car without a model. */
  modelUri?: string;
  status?: CarStatus;
  description?: string;
  minimumRentalDays?: number;
}

export type AvailabilityKind = 'offered' | 'withdrawn';

/** Stored period, as its owner sees it (`availability.private`). links: self, car, neighborhood. */
export interface AvailabilityDto {
  startDate: string;
  endDate: string;
  dayPrice: number;
  startPointStreet: string;
  startPointNumber?: string | null;
  checkInTime: string;
  checkOutTime: string;
  kind: AvailabilityKind;
  links: Links & { car?: string; neighborhood?: string };
}

/**
 * Offered segment of the calendar: days in a row that one period decides. It is computed, so it has no `self`;
 * `links.availability` is the period to edit.
 */
export interface OfferedStretchDto {
  from: string;
  to: string;
  dayPrice: number;
  checkInTime: string;
  checkOutTime: string;
  location: string;
  links: { availability?: string; car?: string; neighborhood?: string };
}

/** Body that withdraws days. */
export interface AvailabilityWithdrawDto {
  kind: 'withdrawn';
  startDate: string;
  endDate: string;
}

/** Body that creates or edits a period. */
export interface AvailabilityCreateDto {
  startDate: string;
  endDate: string;
  dayPrice: number;
  startPointStreet: string;
  startPointNumber?: string;
  neighborhoodUri: string;
  checkInTime: string;
  checkOutTime: string;
}

export type PictureKind = 'image' | 'video';

/** Item of the gallery. links: self (the bytes), car. */
export interface PictureDto {
  displayOrder: number;
  kind: PictureKind;
  contentType: string;
  links: Links;
}

/** Brand of the catalog. links: self, models. */
export interface BrandDto {
  name: string;
  validated: boolean;
  links: Links;
}

/** Model of the catalog. links: self, brand, price-insight. */
export interface ModelDto {
  name: string;
  type: CarType;
  validated: boolean;
  links: Links & { brand?: string; 'price-insight'?: string };
}

/** Aggregated reservation counts by status for a single car's earnings summary. */
export interface CarEarningsStatusCounts {
  pending: number;
  accepted: number;
  started: number;
  finished: number;
  cancelled: number;
}

/** Per-car earnings dashboard payload (`application/vnd.paw.car.earnings.v1+json`). */
export interface CarEarningsDto {
  totalEarnings: number;
  pendingEarnings: number;
  totalDaysRented: number;
  reservationsThisMonth: number;
  totalReservations: number;
  nextReservationDate?: string | null;
  reservationsByStatus: CarEarningsStatusCounts;
  links: Links & { car: string };
}

/** Neighborhood. links: self, cars. */
export interface NeighborhoodDto {
  name: string;
  links: Links;
}
