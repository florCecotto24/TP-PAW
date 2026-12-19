package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.user.AdminService;

@ExtendWith(MockitoExtension.class)
class BrandCatalogSupportTest {

    private static final PaginationParams FIRST_PAGE = PaginationParams.resolve(1, null, 10, 10);

    @Mock
    private CarBrandService carBrandService;
    @Mock
    private CarModelService carModelService;
    @Mock
    private AdminService adminService;

    private BrandCatalogSupport support;

    @BeforeEach
    void setUp() {
        support = new BrandCatalogSupport(
                carBrandService, adminService, new CatalogResourceAccess(carBrandService, carModelService));
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testListBrandsWithoutTheParamOnlyQueriesValidatedBrandsForNonAdmins() {
        // 1. Arrange — strict stubs: a query with validated=null (pending included) would not match
        Mockito.when(carBrandService.findPage(Boolean.TRUE, 0, 10))
                .thenReturn(new Page<CarBrand>(List.of(), 1, 10, 0));

        // 2. Act
        final Response response = support.listBrands(null, FIRST_PAGE, null);

        // 3. Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testListBrandsWithoutTheParamQueriesEveryBrandForAdmins() {
        // 1. Arrange
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, List.of(new SimpleGrantedAuthority(UserRole.ADMIN.springAuthorityName()))));
        Mockito.when(carBrandService.findPage(null, 0, 10))
                .thenReturn(new Page<CarBrand>(List.of(), 1, 10, 0));

        // 2. Act
        final Response response = support.listBrands(null, FIRST_PAGE, null);

        // 3. Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }
}
