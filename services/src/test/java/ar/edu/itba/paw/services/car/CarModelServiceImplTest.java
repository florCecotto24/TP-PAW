package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelConflictException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.persistence.car.CarModelDao;

@ExtendWith(MockitoExtension.class)
class CarModelServiceImplTest {

    private static final long BRAND_ID = 7L;

    @Mock
    private CarModelDao carModelDao;
    @Mock
    private CarBrandService carBrandService;

    @InjectMocks
    private CarModelServiceImpl carModelService;

    private static CarModel sampleModel(final long id, final String name, final boolean validated) {
        return CarModel.builder()
                .id(id)
                .brand(CarBrand.builder().id(BRAND_ID).name("Honda").validated(true).build())
                .name(name)
                .validated(validated)
                .type(Car.Type.SEDAN)
                .build();
    }

    private void givenTheBrandExists() {
        Mockito.when(carBrandService.findById(BRAND_ID)).thenReturn(
                Optional.of(CarBrand.builder().id(BRAND_ID).name("Honda").validated(true).build()));
    }

    @Test
    void testFindByBrandIdOrderedReturnsWhateverDaoReturns() {
        // 1. Arrange
        final List<CarModel> expected = List.of(sampleModel(1L, "Civic", true));
        Mockito.when(carModelDao.findByBrandIdOrdered(BRAND_ID)).thenReturn(expected);

        // 2. Act
        final List<CarModel> result = carModelService.findByBrandIdOrdered(BRAND_ID);

        // 3. Assert
        Assertions.assertSame(expected, result);
    }

    @Test
    void testFindOrCreateUnvalidatedReturnsEmptyForNullName() {
        // 1. Arrange — no stubs.

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, null, Car.Type.SEDAN);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testFindOrCreateUnvalidatedReturnsEmptyWhenTypeMissingAndModelDoesNotExist() {
        // 1. Arrange — name is not present in the catalog, so creation would be needed but {@code type} is null.
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Civic")).thenReturn(Optional.empty());

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, "Civic", null);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testFindOrCreateUnvalidatedReusesExistingMatchWhenTypeIsNull() {
        // 1. Arrange — when the user picks an existing catalog model, the publish form omits {@code type}.
        final CarModel existing = sampleModel(33L, "Civic", true);
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Civic")).thenReturn(Optional.of(existing));

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, "Civic", null);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertSame(existing, result.get());
    }

    @Test
    void testFindOrCreateUnvalidatedReturnsEmptyForBlankName() {
        // 1. Arrange — no stubs.

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, "   ", Car.Type.SEDAN);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testFindOrCreateUnvalidatedReusesExistingMatchAndDoesNotCreate() {
        // 1. Arrange
        final CarModel existing = sampleModel(33L, "Civic", true);
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Civic")).thenReturn(Optional.of(existing));

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, "  Civic ", Car.Type.SEDAN);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertSame(existing, result.get());
    }

    @Test
    void testFindOrCreateUnvalidatedCreatesUnvalidatedModelWhenAbsent() {
        // 1. Arrange
        final CarModel created = sampleModel(99L, "Cybertruck", false);
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Cybertruck")).thenReturn(Optional.empty());
        Mockito.when(carModelDao.create(BRAND_ID, "Cybertruck", false, Car.Type.PICKUP)).thenReturn(created);

        // 2. Act
        final Optional<CarModel> result = carModelService.findOrCreateUnvalidated(BRAND_ID, "Cybertruck", Car.Type.PICKUP);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertSame(created, result.get());
    }

    @Test
    void testFindOrCreateUnvalidatedAnswersConflictWhenAConcurrentRequestCreatesItFirst() {
        // 1. Arrange — the lookup finds nothing, but the insert hits the unique (brand, name).
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Civic")).thenReturn(Optional.empty());
        Mockito.when(carModelDao.create(BRAND_ID, "Civic", false, Car.Type.SEDAN))
                .thenThrow(new DataIntegrityViolationException("car_models_brand_name_lower_uidx"));

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarModelConflictException.class,
                () -> carModelService.findOrCreateUnvalidated(BRAND_ID, "Civic", Car.Type.SEDAN));
    }

    @Test
    void testCreateUnvalidatedAnswersConflictWhenAConcurrentRequestCreatesItFirst() {
        // 1. Arrange — the lookup finds nothing, but the insert hits the unique (brand, name).
        givenTheBrandExists();
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Accord")).thenReturn(Optional.empty());
        Mockito.when(carModelDao.create(BRAND_ID, "Accord", false, Car.Type.SEDAN))
                .thenThrow(new DataIntegrityViolationException("car_models_brand_name_lower_uidx"));

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarModelConflictException.class,
                () -> carModelService.createUnvalidated(BRAND_ID, "Accord", Car.Type.SEDAN));
    }

    @Test
    void testCreateUnvalidatedCreatesAPendingModelOfTheBrand() {
        // 1. Arrange
        final CarModel created = sampleModel(99L, "Prelude", false);
        givenTheBrandExists();
        Mockito.when(carModelDao.findByBrandIdAndNameIgnoreCase(BRAND_ID, "Prelude")).thenReturn(Optional.empty());
        Mockito.when(carModelDao.create(BRAND_ID, "Prelude", false, Car.Type.COUPE)).thenReturn(created);

        // 2. Act
        final Optional<CarModel> result = carModelService.createUnvalidated(BRAND_ID, " Prelude ", Car.Type.COUPE);

        // 3. Assert
        Assertions.assertEquals(Optional.of(created), result);
    }

    @Test
    void testCreateUnvalidatedRejectsAModelOfAMissingBrand() {
        // 1. Arrange
        Mockito.when(carBrandService.findById(BRAND_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class,
                () -> carModelService.createUnvalidated(BRAND_ID, "Accord", Car.Type.SEDAN));
    }

    @Test
    void testMarkAsValidatedApprovesThePendingModel() {
        // 1. Arrange
        final CarModel pending = sampleModel(8L, "Prologue", false);
        Mockito.when(carModelDao.findById(8L)).thenReturn(Optional.of(pending));

        // 2. Act
        final CarModel approved = carModelService.markAsValidated(8L);

        // 3. Assert
        Assertions.assertSame(pending, approved);
        Assertions.assertTrue(approved.isValidated());
    }

    @Test
    void testFindByIdForUpdateReturnsTheLockedModel() {
        // 1. Arrange
        final CarModel locked = sampleModel(8L, "Waiting", false);
        Mockito.when(carModelDao.findByIdForUpdate(8L)).thenReturn(Optional.of(locked));

        // 2. Act
        final Optional<CarModel> result = carModelService.findByIdForUpdate(8L);

        // 3. Assert
        Assertions.assertSame(locked, result.orElseThrow());
    }

    @Test
    void testMarkAsValidatedRejectsAnUnknownModel() {
        // 1. Arrange
        Mockito.when(carModelDao.findById(8L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> carModelService.markAsValidated(8L));
    }
}
