package ar.edu.itba.paw.services.location;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.persistence.location.LocationDao;

@ExtendWith(MockitoExtension.class)
public class LocationServiceImplTest {

    @Mock
    private LocationDao locationDao;

    @InjectMocks
    private LocationServiceImpl locationService;

    @Test
    public void testResolveSearchNeighborhoodIdNull() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId(null).isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdBlank() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId("   ").isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdZero() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId("0").isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdNegative() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId("-3").isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdNotANumber() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId("x").isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdWhenCatalogHasRow() {
        // 1.Arrange
        final Neighborhood n = new Neighborhood(5L, "Palermo");
        Mockito.when(locationDao.findNeighborhoodById(5L)).thenReturn(Optional.of(n));

        // 2.Act
        final Optional<Long> result = locationService.resolveSearchNeighborhoodId(" 5 ");

        // 3.Assert
        Assertions.assertEquals(Optional.of(5L), result);
    }

    @Test
    public void testResolveSearchNeighborhoodIdWhenUnknownId() {
        // 1.Arrange
        Mockito.when(locationDao.findNeighborhoodById(9L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodId("9").isEmpty());
    }

    @Test
    public void testResolveSearchNeighborhoodIdsDedupesAndKeepsOrder() {
        // 1.Arrange
        final Neighborhood a = new Neighborhood(1L, "A");
        final Neighborhood b = new Neighborhood(2L, "B");
        Mockito.when(locationDao.findNeighborhoodById(1L)).thenReturn(Optional.of(a));
        Mockito.when(locationDao.findNeighborhoodById(2L)).thenReturn(Optional.of(b));

        // 2.Act
        final List<Long> result = locationService.resolveSearchNeighborhoodIds(List.of("2", "1", "2", "bad", "0"));

        // 3.Assert
        Assertions.assertEquals(List.of(2L, 1L), result);
    }

    @Test
    public void testResolveSearchNeighborhoodIdsFromNullArray() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(locationService.resolveSearchNeighborhoodIds((String[]) null).isEmpty());
    }
}
