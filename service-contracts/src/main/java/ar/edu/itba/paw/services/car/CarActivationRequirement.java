package ar.edu.itba.paw.services.car;

import ar.edu.itba.paw.models.domain.car.Car;

/** What a car needs to be {@link Car.Status#ACTIVE}, in the order they are asked for. */
public enum CarActivationRequirement {
    CBU,
    IDENTITY,
    INSURANCE,
    MODEL,
    PHOTO
}
