import type { TFunction } from 'i18next';

/** Brand and model of a car, or what to call one whose model was rejected. */
export function carName(car: { brandName?: string | null; modelName?: string | null }, t: TFunction): string {
  return [car.brandName, car.modelName].filter(Boolean).join(' ') || t('common.carWithoutModel');
}
