package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.ModelDto;
import ar.edu.itba.paw.webapp.dto.rest.PriceMarketInsightDto;
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * HTTP orchestration for the one catalog models collection ({@code /models}, canonical item
 * {@code /models/{id}}). A brand's models are the {@code brand=<brand URN>} filter, not a second
 * collection under the brand.
 */
@Component
public final class ModelCatalogSupport {

    private final CarBrandService carBrandService;
    private final CarModelService carModelService;
    private final CarService carService;
    private final CarMarketInsightService carMarketInsightService;
    private final AdminService adminService;
    private final CatalogResourceAccess catalogResourceAccess;

    public ModelCatalogSupport(
            final CarBrandService carBrandService,
            final CarModelService carModelService,
            final CarService carService,
            final CarMarketInsightService carMarketInsightService,
            final AdminService adminService,
            final CatalogResourceAccess catalogResourceAccess) {
        this.carBrandService = carBrandService;
        this.carModelService = carModelService;
        this.carService = carService;
        this.carMarketInsightService = carMarketInsightService;
        this.adminService = adminService;
        this.catalogResourceAccess = catalogResourceAccess;
    }

    /**
     * {@code GET /models}: with {@code brand} the brand's models; without it, every validated model,
     * or the admin moderation queue with {@code validated=false}. Pending models are admin-only.
     */
    public Response listModels(
            final String brandUri,
            final Boolean validated,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        if (brandUri != null) {
            return listModelsForBrand(RestUriPaths.parseBrandId(brandUri), validated, uriInfo);
        }
        if (Boolean.FALSE.equals(validated)) {
            return listPendingModels(paging, uriInfo);
        }
        final List<CarModel> models = carModelService.findAllOrderedGroupedByBrand().stream()
                .filter(CarModel::isValidated)
                .collect(Collectors.toList());
        return modelList(models, uriInfo);
    }

    /** {@code POST /models}: the brand comes as a URN in the body; {@code 201} + {@code Location}. */
    public Response createModel(final ModelCreateForm form, final UriInfo uriInfo) {
        if (form.getBrand() == null || form.getBrand().isBlank()) {
            throw new BadRequestException("The model needs the brand URN.");
        }
        final long brandId = RestUriPaths.parseBrandId(form.getBrand());
        carBrandService.findById(brandId)
                .orElseThrow(() -> new CarBrandNotFoundException(brandId));
        final Car.Type type = CarRestEnums.parseType(form.getType());
        final CarModel model = carModelService.createUnvalidated(brandId, form.getName(), type)
                .orElseThrow(() -> new IllegalStateException("Model name and type required"));
        final URI location = RestUriUtils.modelUri(uriInfo, model.getId());
        return Response.created(location).entity(ModelDto.from(model, uriInfo)).build();
    }

    public CarModel requireModel(final long modelId) {
        return carModelService.findById(modelId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
    }

    public ModelDto toDto(final CarModel model, final UriInfo uriInfo) {
        return ModelDto.from(model, uriInfo);
    }

    /** {@code GET /models/{id}} → {@code 200}; pending models are hidden from non-admins by {@code @PreAuthorize}. */
    public Response getModel(final long modelId, final UriInfo uriInfo) {
        return Response.ok(toDto(requireModel(modelId), uriInfo)).build();
    }

    public Response approveModelIfRequested(final long modelId, final boolean validated, final UriInfo uriInfo) {
        requireModel(modelId);
        if (validated) {
            approveModel(modelId);
        }
        return Response.ok(toDto(requireModel(modelId), uriInfo)).build();
    }

    public void approveModel(final long modelId) {
        requireModel(modelId);
        adminService.validateCatalogEntry(modelId);
    }

    public void rejectModel(final long modelId) {
        adminService.rejectCatalogEntry(modelId);
    }

    /** Admin {@code DELETE /models/{id}}: catalog rejection → {@code 204}. */
    public Response rejectModelById(final long modelId) {
        requireModel(modelId);
        rejectModel(modelId);
        return Response.noContent().build();
    }

    public Response priceInsightResponse(final long modelId, final Long excludeCarId, final UriInfo uriInfo) {
        requireModel(modelId);
        if (excludeCarId == null) {
            return Response.noContent().build();
        }
        final Car car = carService.getCarById(excludeCarId)
                .orElseThrow(() -> new CarNotFoundException(excludeCarId));
        final long carModelId = car.getCarModel()
                .map(CarModel::getId)
                .orElse(-1L);
        if (carModelId != modelId) {
            throw new CarNotFoundException(excludeCarId);
        }
        return carMarketInsightService.getPriceMarketInsightForCar(car, excludeCarId)
                .map(insight -> Response.ok(PriceMarketInsightDto.from(insight, modelId, uriInfo)).build())
                .orElse(Response.noContent().build());
    }

    private Response listModelsForBrand(final long brandId, final Boolean validated, final UriInfo uriInfo) {
        // A pending brand is hidden from non-admins: filtering by it is the same 404 as by a missing brand.
        catalogResourceAccess.requireViewableBrand(brandId);
        final List<CarModel> models;
        if (validated == null || Boolean.TRUE.equals(validated)) {
            models = carModelService.findValidatedByBrandIdOrdered(brandId);
        } else {
            requireAdmin();
            models = carModelService.findByBrandIdOrdered(brandId);
        }
        return modelList(models, uriInfo);
    }

    /** Admin moderation queue of pending models, across brands, SQL-paginated. */
    private Response listPendingModels(final PaginationParams paging, final UriInfo uriInfo) {
        requireAdmin();
        final Page<CarModel> modelPage =
                carModelService.findPendingPage(paging.getZeroBasedPage(), paging.getPageSize());
        final List<ModelDto> dtos = modelPage.getContent().stream()
                .map(model -> ModelDto.from(model, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return Response.noContent().build();
        }
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<ModelDto>>(dtos) {})
                .header("X-Total-Count", modelPage.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) modelPage.getTotalItems());
        return builder.build();
    }

    private static Response modelList(final List<CarModel> models, final UriInfo uriInfo) {
        final List<ModelDto> dtos = models.stream()
                .map(model -> ModelDto.from(model, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return Response.noContent().build();
        }
        return Response.ok(new GenericEntity<List<ModelDto>>(dtos) {})
                .header("X-Total-Count", dtos.size())
                .build();
    }

    private static void requireAdmin() {
        if (!AuthenticationAuthorities.hasAdminRole(SecurityContextHolder.getContext().getAuthentication())) {
            throw new AccessDeniedException("Admin role required.");
        }
    }
}
