import type { TFunction } from 'i18next';
import type { CarDto } from './types';

/** Brand and model of a car, or what to call one whose model was rejected. */
export function carName(car: Pick<CarDto, 'brandName' | 'modelName'>, t: TFunction): string {
  return [car.brandName, car.modelName].filter(Boolean).join(' ') || t('owner.carWithoutModel');
}
