package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ar.edu.itba.paw.models.dto.car.CarCard;

class CarLinksTest {

    private static final String BASE = "http://localhost/paw-2026a-08/api/";

    private UriInfo uriInfo;

    @BeforeEach
    void setUp() {
        uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getBaseUriBuilder()).thenAnswer(invocation -> UriBuilder.fromUri(BASE));
    }

    @Test
    void testCoverLinkIsTheCanonicalPictureUrn() {
        // 1.Arrange
        final CarCard card = CarCard.builder().carId(42L).brand("Fiat").model("Cronos").coverPictureId(9L).build();

        // 2.Act
        final LinksDto links = CarLinks.forCarCard(card, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "cars/42/pictures/9", links.get("cover"));
    }

    @Test
    void testCoverLinkIsOmittedWhenTheCarHasNoPicture() {
        // 1.Arrange
        final CarCard card = CarCard.builder().carId(42L).brand("Fiat").model("Cronos").build();

        // 2.Act
        final LinksDto links = CarLinks.forCarCard(card, uriInfo);

        // 3.Assert
        Assertions.assertFalse(links.containsKey("cover"));
    }
}
