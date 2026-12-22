// Adaptador de la API para el área OWNER. Centraliza llamadas y MIME types para
// que las páginas queden delgadas. Sigue el contrato (vendor MIME, hipervínculos,
// paginación por header). Reusa el cliente del core (sessionClient).

import { queryClient } from '../../queryClient';
import { sessionClient } from '../../session/sessionStore';
import { getCollectionPath } from '../../api/apiDiscovery';
import { openAuthenticatedBinary } from '../../api/openAuthenticatedBinary';
import { MediaTypes } from '../../api/mediaTypes';
import type { ApiResponse } from '../../api/client';
import { followAllPages } from '../../api/client';
import { encodeMultipart } from '../../api/multipart';
import type { UserDto } from '../../api/types';
import { idFromUri, withoutQueryParam } from '../../api/uri';
import type {
  AvailabilityCreateDto,
  AvailabilityDto,
  AvailabilityWithdrawDto,
  BrandDto,
  CarCreateDto,
  CarDto,
  CarEarningsDto,
  CarSummaryDto,
  CarPatchDto,
  CarStatus,
  ModelDto,
  NeighborhoodDto,
  OfferedStretchDto,
  PictureDto,
} from './types';

// Las URN de los DTOs son del tipo "/cars/42". Las rutas del SPA usan :id, así
// que necesitamos pasar de URN -> id y de id -> URN (sin armar URLs "a mano":
// reconstruimos la MISMA URN canónica que la API ya nos dio en `links.self`).
// idFromUri vive en api/uri (helper compartido); se re-exporta para no tocar
// los call sites que lo importan desde aquí.
export { idFromUri };

/** After the owner changes a car, its public page, the search and the home read it again instead of the cached copy. */
async function refreshingPublicViews<T>(request: Promise<ApiResponse<T>>): Promise<ApiResponse<T>> {
  const response = await request;
  void queryClient.invalidateQueries({ queryKey: ['browse'] });
  return response;
}

// ---- Publisher / prerequisitos (identidad + CBU) ----
// Antes de publicar hay que tener (a) identidad cargada y (b) CBU: los dos salen del recurso user.

/** GET /users/{id} → UserDto (para releer identidad/cbu tras cargarlos). Es el usuario propio
 *  (publisher), así que pide la vista PRIVADA: necesita el cbu, que no viaja en la vista pública. */
export function fetchUser(userUri: string): Promise<ApiResponse<UserDto>> {
  return sessionClient.get<UserDto>(userUri, { accept: MediaTypes.userPrivate });
}

/** PATCH /users/{id} con { cbu } (carga del CBU del publisher; respuesta en vista privada). */
export function patchCbu(userUri: string, cbu: string): Promise<ApiResponse<UserDto>> {
  return sessionClient.patch<UserDto>(userUri, { cbu }, {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.user,
  });
}

/**
 * Sigue `user.links.identityDocument` para subir el documento de identidad.
 * Mismo mecanismo que usa el área PROFILE y reservas. Tras subirlo, la identidad
 * queda "en revisión" (identityValidated lo fija el admin), pero el documento ya
 * está en el sistema y el prerequisito de publicación se considera cumplido.
 */
export function uploadIdentityDocument(
  user: UserDto,
  file: File,
): Promise<ApiResponse<unknown>> {
  const identityDocument = user.links.identityDocument;
  if (!identityDocument) throw new Error('owner.user.missingIdentityDocumentLink');
  return sessionClient.request(identityDocument, {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}

// ---- Catálogo ----
/** Every brand of the catalog, page after page: the picker shows the whole list. */
export function fetchBrands(): Promise<ApiResponse<BrandDto[]>> {
  return followAllPages<BrandDto>(sessionClient, getCollectionPath('brands'), { accept: MediaTypes.brand });
}

/** Every model of a brand, page after page from its `models` link. */
export function fetchModels(brand: BrandDto): Promise<ApiResponse<ModelDto[]>> {
  return followAllPages<ModelDto>(sessionClient, brand.links.models, { accept: MediaTypes.model });
}

export function createBrand(name: string): Promise<ApiResponse<BrandDto>> {
  return sessionClient.post<BrandDto>(getCollectionPath('brands'), { name }, {
    accept: MediaTypes.brand,
    contentType: MediaTypes.brand,
  });
}

export function createModel(
  brand: BrandDto,
  name: string,
  type: string,
): Promise<ApiResponse<ModelDto>> {
  return sessionClient.post<ModelDto>(getCollectionPath('models'), { brand: brand.links.self, name, type }, {
    accept: MediaTypes.model,
    contentType: MediaTypes.model,
  });
}

// ---- Cars ----
export interface OwnerCarsQuery {
  page?: number;
  q?: string;
  status?: CarStatus[];
  category?: string[];
  transmission?: string[];
  powertrain?: string[];
  priceMin?: number;
  priceMax?: number;
  rating?: string[];
  sort?: string;
}

/** `carsLink` (`owned-cars`) asks for every status; the statuses chosen in the filter replace that. */
export function fetchOwnerCars(
  carsLink: string,
  opts: OwnerCarsQuery = {},
): Promise<ApiResponse<CarSummaryDto[]>> {
  const link = opts.status?.length ? withoutQueryParam(carsLink, 'status') : carsLink;
  return sessionClient.get<CarSummaryDto[]>(link, {
    accept: MediaTypes.carSummary,
    query: {
      page: opts.page ?? 1,
      q: opts.q || undefined,
      status: opts.status?.length ? opts.status : undefined,
      category: opts.category?.length ? opts.category : undefined,
      transmission: opts.transmission?.length ? opts.transmission : undefined,
      powertrain: opts.powertrain?.length ? opts.powertrain : undefined,
      priceMin: opts.priceMin != null ? String(opts.priceMin) : undefined,
      priceMax: opts.priceMax != null ? String(opts.priceMax) : undefined,
      rating: opts.rating?.length ? opts.rating : undefined,
      sort: opts.sort || undefined,
    },
  });
}

export function fetchCar(carSelf: string): Promise<ApiResponse<CarDto>> {
  return sessionClient.follow<CarDto>(carSelf, { accept: MediaTypes.carPrivate });
}

/**
 * POST /cars como multipart/form-data: parte `car` (JSON, sin filename),
 * `pictures` e `insurance` opcional. El body se arma a mano con boundary
 * explícito: si el browser manda `multipart/form-data` sin boundary, Jersey
 * responde 400 genérico ({@code BadRequestException} / ~68 bytes).
 */
export async function publishCar(
  car: CarCreateDto,
  pictures: File[],
  insurance: File | null,
): Promise<ApiResponse<CarDto>> {
  const parts = [
    {
      name: 'car',
      value: JSON.stringify(car),
      contentType: MediaTypes.car,
    },
    ...pictures.map((pic) => ({
      name: 'pictures',
      value: pic,
      filename: pic.name || 'picture',
      contentType: pic.type || 'application/octet-stream',
    })),
  ];
  if (insurance) {
    parts.push({
      name: 'insurance',
      value: insurance,
      filename: insurance.name || 'insurance',
      contentType: insurance.type || 'application/octet-stream',
    });
  }

  const { body, contentType } = await encodeMultipart(parts);
  return refreshingPublicViews(sessionClient.post<CarDto>(getCollectionPath('cars'), body, {
    accept: MediaTypes.carPrivate,
    contentType,
  }));
}

export function patchCar(carSelf: string, patch: CarPatchDto): Promise<ApiResponse<CarDto>> {
  return refreshingPublicViews(sessionClient.patch<CarDto>(carSelf, patch, {
    accept: MediaTypes.carPrivate,
    contentType: MediaTypes.car,
  }));
}

export function deactivateCar(carSelf: string): Promise<ApiResponse<unknown>> {
  return refreshingPublicViews(sessionClient.del(carSelf, { accept: MediaTypes.car }));
}

export function fetchCarEarnings(earningsLink: string): Promise<ApiResponse<CarEarningsDto>> {
  return sessionClient.follow<CarEarningsDto>(earningsLink, { accept: MediaTypes.carEarnings });
}

// ---- Availabilities (sub-recurso) ----
/**
 * Every stretch the car offers, reserved days and a paused car included (`offered=true`, for the owner): one GET for
 * all the months of the calendar.
 */
export async function fetchOfferedStretches(car: CarDto): Promise<OfferedStretchDto[]> {
  const segments = car.links['bookable-segments'];
  if (!segments) throw new Error('owner.availability.missingSegmentsLink');
  const res = await sessionClient.follow<OfferedStretchDto[]>(segments, {
    accept: MediaTypes.bookableSegment,
    query: { offered: true },
  });
  return res.data ?? [];
}

/** The stretches with some day between `from` and `until`, both included; each one whole. */
export function stretchesInRange(stretches: OfferedStretchDto[], from: string, until: string): OfferedStretchDto[] {
  return stretches.filter((stretch) => stretch.from <= until && from <= stretch.to);
}

export function createAvailability(
  car: CarDto,
  body: AvailabilityCreateDto,
): Promise<ApiResponse<AvailabilityDto>> {
  return refreshingPublicViews(sessionClient.request<AvailabilityDto>(car.links.availabilities, {
    method: 'POST',
    accept: MediaTypes.availabilityPrivate,
    contentType: MediaTypes.availability,
    body,
  }));
}

/** Stable UI key of a stretch: a computed value with no URN of its own, but its days belong to no other. */
export function stretchIdentity(stretch: Pick<OfferedStretchDto, 'from' | 'to'>): string {
  return `${stretch.from}:${stretch.to}`;
}

/**
 * The stored period a stretch comes from (`links.availability`): the resource that is edited. The stretch only
 * has its own dates and the public location; the owner's copy of the period (`availability.private`) adds the
 * street number.
 */
export function fetchAvailability(link: string): Promise<ApiResponse<AvailabilityDto>> {
  return sessionClient.follow<AvailabilityDto>(link, { accept: MediaTypes.availabilityPrivate });
}

/** Edits a stored period with one PATCH on its `self`: the server applies it in a single transaction. */
export function updateAvailability(
  period: AvailabilityDto,
  body: AvailabilityCreateDto,
): Promise<ApiResponse<AvailabilityDto>> {
  return refreshingPublicViews(sessionClient.patch<AvailabilityDto>(period.links.self, body, {
    accept: MediaTypes.availabilityPrivate,
    contentType: MediaTypes.availability,
  }));
}

/** Withdraws exactly the days of a stretch: a POST that creates a withdrawn row over them. */
export function withdrawStretch(
  car: CarDto,
  stretch: OfferedStretchDto,
): Promise<ApiResponse<AvailabilityDto>> {
  const body: AvailabilityWithdrawDto = { kind: 'withdrawn', startDate: stretch.from, endDate: stretch.to };
  return refreshingPublicViews(sessionClient.request<AvailabilityDto>(car.links.availabilities, {
    method: 'POST',
    accept: MediaTypes.availabilityPrivate,
    contentType: MediaTypes.availability,
    body,
  }));
}

// ---- Gallery (sub-recurso débil) ----
export async function fetchPictures(car: CarDto): Promise<ApiResponse<PictureDto[]>> {
  const pictures = car.links.pictures;
  if (!pictures) throw new Error('owner.pictures.missingLink');
  const res = await followAllPages<PictureDto>(sessionClient, pictures, {
    accept: MediaTypes.picture,
  });
  return {
    ...res,
    data: (res.data ?? []).sort((a, b) => a.displayOrder - b.displayOrder),
  };
}

export async function addPicture(
  car: CarDto,
  file: File,
): Promise<ApiResponse<unknown>> {
  const pictures = car.links.pictures;
  if (!pictures) throw new Error('owner.pictures.missingLink');
  const parts = [
    {
      name: 'file',
      value: file,
      filename: file.name || 'picture',
      contentType: file.type || 'application/octet-stream',
    },
  ];
  const { body, contentType } = await encodeMultipart(parts);
  return refreshingPublicViews(sessionClient.request(pictures, {
    method: 'POST',
    accept: MediaTypes.picture,
    body,
    contentType,
  }));
}

export function deletePicture(picture: PictureDto): Promise<ApiResponse<unknown>> {
  const self = picture.links.self;
  if (!self) throw new Error('owner.pictures.missingSelfLink');
  return refreshingPublicViews(sessionClient.del(self, { accept: MediaTypes.picture }));
}

// ---- Insurance (binario, con el tipo del archivo, PUT) ----
export function uploadInsurance(car: CarDto, file: File): Promise<ApiResponse<unknown>> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return sessionClient.put(insurance, file, {
    contentType: file.type || 'application/octet-stream',
    extraHeaders: file.name ? { 'X-Ryden-Filename': file.name } : undefined,
  });
}

export async function openInsurance(car: CarDto): Promise<boolean> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return openAuthenticatedBinary(insurance);
}

export function deleteInsurance(car: CarDto): Promise<ApiResponse<unknown>> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return sessionClient.del(insurance);
}

// ---- Neighborhoods (catálogo para el select de disponibilidad) ----
export function fetchNeighborhoods(): Promise<ApiResponse<NeighborhoodDto[]>> {
  return sessionClient.get<NeighborhoodDto[]>(getCollectionPath('neighborhoods'), {
    accept: MediaTypes.neighborhood,
  });
}

/** The catalog model a car links to (`links.model`); a pending one is for admins and the owner of a car of it. */
export function fetchModel(modelLink: string): Promise<ApiResponse<ModelDto>> {
  return sessionClient.follow<ModelDto>(modelLink, { accept: MediaTypes.model });
}
