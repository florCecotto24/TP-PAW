package ar.edu.itba.paw.webapp.dto.rest;

import javax.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /users/{id}/favorites} ({@code favorite.v1+json}).
 */
public final class FavoriteCreateDto {

    @NotBlank(message = "{validation.favorite.car.notBlank}")
    private String car;

    public FavoriteCreateDto() {
    }

    public String getCar() {
        return car;
    }

    public void setCar(final String car) {
        this.car = car;
    }
}
