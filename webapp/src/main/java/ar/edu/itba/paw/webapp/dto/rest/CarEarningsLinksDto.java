package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a car earnings summary ({@code car.earnings.v1}). */
public final class CarEarningsLinksDto extends ResourceLinksDto {

    private String car;

    private CarEarningsLinksDto() {
    }

    public static CarEarningsLinksDto of(final String selfUri, final String carUri) {
        final CarEarningsLinksDto links = new CarEarningsLinksDto();
        links.setSelf(selfUri);
        links.car = carUri;
        return links;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }
}
