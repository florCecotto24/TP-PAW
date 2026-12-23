package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.user.AdminService;

@ExtendWith(MockitoExtension.class)
class BrandCatalogSupportTest {

    private static final PaginationParams FIRST_PAGE = PaginationParams.resolve(1, null, 10, 10);

    @Mock
    private CarBrandService carBrandService;
    @Mock
    private AdminService adminService;

    private BrandCatalogSupport support;

    @BeforeEach
    void setUp() {
        support = new BrandCatalogSupport(carBrandService, adminService);
    }

    @Test
    void testListBrandsWithoutTheParamAsksOnlyForTheValidatedBrands() {
        // 1. Arrange
        Mockito.when(carBrandService.findPage(Boolean.TRUE, false, 0, 10))
                .thenReturn(new Page<CarBrand>(List.of(), 1, 10, 0));

        // 2. Act
        final Response response = support.listBrands(null, false, FIRST_PAGE, null);

        // 3. Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }
}
