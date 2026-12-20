package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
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

    private static Car carWithModel(final boolean validated) {
        final CarBrand brand = CarBrand.builder().id(3L).name("Fiat").validated(validated).build();
        final Car car = Car.builder()
                .id(42L).owner(User.identities(10L, "owner@test.com", "Owner", "Test")).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .build();
        car.setCarModel(CarModel.builder()
                .id(7L).brand(brand).name("Cronos").type(Car.Type.SEDAN).validated(validated)
                .build());
        return car;
    }

    @Test
    void testCatalogLinksPointToTheValidatedModel() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final LinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "models/7", links.get("model"));
        Assertions.assertEquals(BASE + "brands/3", links.get("brand"));
    }

    @Test
    void testPriceInsightAlreadyNamesTheCarToLeaveOut() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final LinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert — the client follows the link; it never adds the car itself
        Assertions.assertEquals(
                BASE + "models/7/price-insight?excludeCar=http%3A%2F%2Flocalhost%2Fpaw-2026a-08%2Fapi%2Fcars%2F42",
                links.get("price-insight"));
    }

    @Test
    void testCatalogLinksAreOmittedWhileTheModelIsPending() {
        // 1.Arrange: a pending model answers 404 to everyone but admins
        final Car car = carWithModel(false);

        // 2.Act
        final LinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert
        Assertions.assertNull(links.get("model"));
        Assertions.assertNull(links.get("brand"));
        Assertions.assertNull(links.get("price-insight"));
    }
}
