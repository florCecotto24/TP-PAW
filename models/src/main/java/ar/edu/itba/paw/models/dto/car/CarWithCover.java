package ar.edu.itba.paw.models.dto.car;

import ar.edu.itba.paw.models.domain.car.Car;

/** A car and the id of its cover picture, {@code null} when it has no photo. */
public record CarWithCover(Car car, Long coverPictureId) {
}
