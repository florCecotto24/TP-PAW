// Tipos del área OWNER, derivados de openapi.yaml (schemas Car*, Availability*,
// Picture, Brand*, Model*, Neighborhood). Solo el subconjunto que consumen las
// páginas de esta feature. El core ya define `Links`/`PageLinks` en api/types.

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

/** Teaser de auto para colecciones (mis autos, favoritos). */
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

/** DTO de auto (lectura completa). `links`: self, owner, model, brand, price-insight, cover, pictures, availabilities, bookable-segments, insurance, reviews, similar. */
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
    reviews?: string;
    similar?: string;
    model?: string;
    brand?: string;
  };
}

/** Cuerpo del POST /cars (parte `car` del multipart, o JSON puro). */
export interface CarCreateDto {
  plate: string;
  year?: number;
  powertrain: Powertrain;
  transmission: Transmission;
  description?: string;
  minimumRentalDays?: number;
  // Catálogo: por nombre (crea/reusa) o por URN de modelo existente.
  brandName?: string;
  modelName?: string;
  type?: CarType;
  modelUri?: string;
}

/** Cuerpo del PATCH /cars/{id}: transición de estado y/o edición parcial. */
export interface CarPatchDto {
  /** Only for a car without a model. */
  modelUri?: string;
  status?: CarStatus;
  description?: string;
  minimumRentalDays?: number;
}

export type AvailabilityKind = 'offered' | 'withdrawn';

/** Período guardado, en la representación del dueño (`availability.private`). `links`: self, car, neighborhood. */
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
 * Tramo ofrecido del calendario: días seguidos que decide un mismo período. Es un valor calculado, sin `self`;
 * `links.availability` es el período del que sale, que es el que se edita.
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

/** Cuerpo del POST availabilities que retira días. */
export interface AvailabilityWithdrawDto {
  kind: 'withdrawn';
  startDate: string;
  endDate: string;
}

/** Cuerpo del POST/PATCH availabilities. */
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

/** Item de galería. `links`: self (bytes), car. */
export interface PictureDto {
  displayOrder: number;
  kind: PictureKind;
  contentType: string;
  links: Links;
}

/** Marca de catálogo. `links`: self, models. */
export interface BrandDto {
  name: string;
  validated: boolean;
  links: Links;
}

/** Modelo de catálogo. `links`: self, brand, price-insight. */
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

/** Barrio (select de ubicación en disponibilidad). `links`: self. */
export interface NeighborhoodDto {
  name: string;
  links: Links;
}
