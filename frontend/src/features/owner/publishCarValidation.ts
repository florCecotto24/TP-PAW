import type { TFunction } from 'i18next';
import { getClientConfig, megabytesToBytes, type ClientConfigDto } from '../../api/clientConfig';

export function currentCarYearMax(): number {
  return new Date().getFullYear();
}

function carLimits() {
  return getClientConfig().car;
}

function uploadLimits() {
  return getClientConfig().upload;
}

export function normalizePlate(raw: string): string {
  return raw.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, carLimits().plateMaxLength);
}

export function normalizeYearDigits(raw: string): string {
  return raw.replace(/\D/g, '').slice(0, 4);
}

/**
 * Validación del año de fabricación (opcional), alineada con
 * {@code CarCreateFormValidator} / mensajes {@code validation.year.min|max}.
 * Vacío = OK. Devuelve clave i18n o null.
 */
export function validatePublishCarYear(year: string): string | null {
  const limits = carLimits();
  const yearRaw = year.trim();
  if (!yearRaw) return null;
  if (!/^\d{1,4}$/.test(yearRaw)) return 'owner.publish.errors.yearInvalid';
  const yearNum = Number(yearRaw);
  if (yearNum < limits.yearMin) return 'owner.publish.errors.yearMin';
  if (yearNum > currentCarYearMax()) return 'owner.publish.errors.yearMax';
  return null;
}

/** Licence plate — {@code validation.plate.notBlank} / {@code validation.plate.size}. */
export function validatePublishPlate(plate: string): string | null {
  const limits = carLimits();
  const normalized = normalizePlate(plate);
  if (!normalized) return 'owner.publish.errors.plateRequired';
  if (normalized.length < limits.plateMinLength || normalized.length > limits.plateMaxLength) {
    return 'owner.publish.errors.plateSize';
  }
  return null;
}

export function validatePublishNewBrandName(name: string): string | null {
  const limits = carLimits();
  const brand = name.trim();
  if (!brand) return 'owner.publish.errors.brandRequired';
  if (brand.length < limits.brandMinLength || brand.length > limits.brandMaxLength) {
    return 'owner.publish.errors.brandSize';
  }
  return null;
}

export function validatePublishNewModelName(name: string): string | null {
  const limits = carLimits();
  const model = name.trim();
  if (!model) return 'owner.publish.errors.modelRequired';
  if (model.length > limits.modelMaxLength) return 'owner.publish.errors.modelSize';
  return null;
}

export function validatePublishDescription(description: string): string | null {
  const limits = carLimits();
  if (description.trim().length > limits.descriptionMaxLength) {
    return 'owner.publish.errors.descriptionSize';
  }
  return null;
}

export function validatePublishMinimumRentalDays(raw: string): string | null {
  const minDays = raw ? Number(raw) : 0;
  if (!Number.isFinite(minDays) || minDays < 1) {
    return 'owner.publish.errors.minimumRentalDaysInvalid';
  }
  return null;
}

function isAllowedGalleryMedia(file: File): boolean {
  const type = (file.type || '').toLowerCase();
  if (
    type.startsWith('image/')
    || type === 'video/mp4'
    || type === 'video/webm'
    || type === 'video/quicktime'
  ) {
    return true;
  }
  const name = (file.name || '').toLowerCase();
  return /\.(jpe?g|png|gif|webp|mp4|webm|mov)$/.test(name);
}

/** True for gallery still images (not videos). Exported for cover-selection UI. */
export function isGalleryImageFile(file: File): boolean {
  const type = (file.type || '').toLowerCase();
  if (type.startsWith('image/')) return true;
  if (type.startsWith('video/')) return false;
  return /\.(jpe?g|png|gif|webp)$/.test((file.name || '').toLowerCase());
}

function isImageFile(file: File): boolean {
  return isGalleryImageFile(file);
}

export type PublishCarValidationInput = {
  brandSel: string;
  modelSel: string;
  newBrandName: string;
  newModelName: string;
  plate: string;
  year: string;
  description: string;
  pictures: File[];
  insurance: File | null;
};

export const PUBLISH_GALLERY_ERROR_KEYS: ReadonlySet<string> = new Set([
  'owner.publish.errors.picturesRequired',
  'owner.publish.errors.picturesMax',
  'owner.publish.errors.notGalleryMedia',
  'owner.publish.errors.imageTooLarge',
  'owner.publish.errors.videoTooLarge',
  'owner.publish.errors.photoRequired',
]);

/** Every i18n key (`owner.publish.errors.*`) that fails, in form order; empty when OK. */
export function publishCarValidationErrors(input: PublishCarValidationInput): string[] {
  const upload = uploadLimits();
  const maxImageBytes = megabytesToBytes(upload.maxImageMegabytes);
  const maxVideoBytes = megabytesToBytes(upload.maxCarGalleryVideoMegabytes);
  const maxInsuranceBytes = megabytesToBytes(upload.maxProfileDocumentMegabytes);
  const OTHER = '__other__';
  const errors: string[] = [];
  const add = (key: string | null) => {
    if (key) errors.push(key);
  };

  if (!input.brandSel) {
    errors.push('owner.publish.errors.brandRequired');
  } else if (input.brandSel === OTHER) {
    add(validatePublishNewBrandName(input.newBrandName));
  }

  if (input.brandSel === OTHER) {
    if (input.modelSel !== OTHER) errors.push('owner.publish.errors.modelRequired');
  } else if (!input.modelSel) {
    errors.push('owner.publish.errors.modelSelectRequired');
  }

  if (input.modelSel === OTHER) add(validatePublishNewModelName(input.newModelName));

  add(validatePublishPlate(input.plate));
  add(validatePublishCarYear(input.year));
  add(validatePublishDescription(input.description));
  add(validateGalleryFiles(input.pictures, maxImageBytes, maxVideoBytes));
  add(validateInsuranceFile(input.insurance, maxInsuranceBytes));
  return errors;
}

export type ValidateGalleryOptions = {
  /**
   * When false, skips the “at least one photo” rule so the picker can accept
   * videos first and only warn until a still is added. Submit keeps the default.
   */
  requirePhoto?: boolean;
};

/**
 * Gallery rules for publish. By default requires ≥1 still (submit / full form).
 * Pass {@code requirePhoto: false} while accumulating files in the picker.
 */
export function validateGalleryFiles(
  files: File[],
  maxImageBytes = megabytesToBytes(uploadLimits().maxImageMegabytes),
  maxVideoBytes = megabytesToBytes(uploadLimits().maxCarGalleryVideoMegabytes),
  options: ValidateGalleryOptions = {},
): string | null {
  const requirePhoto = options.requirePhoto !== false;
  const galleryMaxItems = carLimits().galleryMaxItems;
  if (files.length === 0) return 'owner.publish.errors.picturesRequired';
  if (files.length > galleryMaxItems) return 'owner.publish.errors.picturesMax';

  for (const file of files) {
    if (!isAllowedGalleryMedia(file)) return 'owner.publish.errors.notGalleryMedia';
    if (isImageFile(file)) {
      if (file.size > maxImageBytes) return 'owner.publish.errors.imageTooLarge';
    } else if (file.size > maxVideoBytes) {
      return 'owner.publish.errors.videoTooLarge';
    }
  }

  if (requirePhoto && !files.some(isImageFile)) return 'owner.publish.errors.photoRequired';
  return null;
}

/** True when the selection has media but no still photo (soft field hint). */
export function galleryNeedsPhoto(files: File[]): boolean {
  return files.length > 0 && !files.some(isImageFile);
}

export function validateInsuranceFile(
  file: File | null,
  maxInsuranceBytes = megabytesToBytes(uploadLimits().maxProfileDocumentMegabytes),
): string | null {
  if (!file) return null;
  if (file.size > maxInsuranceBytes) return 'owner.publish.errors.insuranceTooLarge';
  return null;
}

export function publishValidationI18nParams() {
  const limits = carLimits();
  const upload = uploadLimits();
  return {
    min: limits.yearMin,
    max: currentCarYearMax(),
    brandMin: limits.brandMinLength,
    brandMax: limits.brandMaxLength,
    modelMax: limits.modelMaxLength,
    plateMin: limits.plateMinLength,
    plateMax: limits.plateMaxLength,
    descriptionMax: limits.descriptionMaxLength,
    galleryMax: limits.galleryMaxItems,
    imageMaxMb: upload.maxImageMegabytes,
    videoMaxMb: upload.maxCarGalleryVideoMegabytes,
    insuranceMaxMb: upload.maxProfileDocumentMegabytes,
  };
}

const VALIDATION_KEY_TO_I18N: Record<string, string> = {
  'validation.year.min': 'owner.publish.errors.yearMin',
  'validation.year.max': 'owner.publish.errors.yearMax',
  'validation.plate.notBlank': 'owner.publish.errors.plateRequired',
  'validation.plate.size': 'owner.publish.errors.plateSize',
  'validation.brand.notBlank': 'owner.publish.errors.brandRequired',
  'validation.brand.size': 'owner.publish.errors.brandSize',
  'validation.model.notBlank': 'owner.publish.errors.modelRequired',
  'validation.model.size': 'owner.publish.errors.modelSize',
  'validation.description.size': 'owner.publish.errors.descriptionSize',
  'validation.noPunctuation': 'owner.publish.errors.noPunctuation',
  'validation.type.notNull': 'owner.publish.errors.typeRequired',
};

/** The worded message of a server validation template key (`{validation.plate.size}`), or null when it is not one of ours. */
export function publishValidationMessage(t: TFunction, raw: string | undefined): string | null {
  const key = VALIDATION_KEY_TO_I18N[(raw ?? '').replace(/^\{|\}$/g, '')];
  return key ? t(key, publishValidationI18nParams()) : null;
}

/** UI maxlength / size hints for the publish form (from client config). */
export function carValidationLimits({ car: limits, upload }: ClientConfigDto) {
  return {
    brandMaxLength: limits.brandMaxLength,
    modelMaxLength: limits.modelMaxLength,
    plateMaxLength: limits.plateMaxLength,
    descriptionMaxLength: limits.descriptionMaxLength,
    maxInsuranceBytes: megabytesToBytes(upload.maxProfileDocumentMegabytes),
  };
}
