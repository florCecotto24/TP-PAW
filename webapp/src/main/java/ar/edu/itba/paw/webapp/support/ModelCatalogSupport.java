package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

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
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.ModelDto;
import ar.edu.itba.paw.webapp.dto.rest.PriceMarketInsightDto;
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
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
    private final CarMarketInsightService carMarketInsightService;
    private final AdminService adminService;
    private final CatalogResourceAccess catalogResourceAccess;
    private final CarResourceAccess carResourceAccess;

    public ModelCatalogSupport(
            final CarBrandService carBrandService,
            final CarModelService carModelService,
            final CarMarketInsightService carMarketInsightService,
            final AdminService adminService,
            final CatalogResourceAccess catalogResourceAccess,
            final CarResourceAccess carResourceAccess) {
        this.carBrandService = carBrandService;
        this.carModelService = carModelService;
        this.carMarketInsightService = carMarketInsightService;
        this.adminService = adminService;
        this.catalogResourceAccess = catalogResourceAccess;
        this.carResourceAccess = carResourceAccess;
    }

    /**
     * {@code GET /models}: one page of validated models, or of pending ones with {@code validated=false}
     * (admin-only in {@code WebAuthConfig}); {@code brand} narrows either to that brand.
     */
    public Response listModels(
            final String brandUri,
            final Boolean validated,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        final Long brandId = brandUri == null ? null : RestUriPaths.parseBrandId(brandUri);
        if (brandId != null) {
            // A pending brand is hidden from non-admins: filtering by it is the same 404 as by a missing brand.
            catalogResourceAccess.requireViewableBrand(brandId);
        }
        final Page<CarModel> modelPage = carModelService.findPage(
                brandId, !Boolean.FALSE.equals(validated), paging.getZeroBasedPage(), paging.getPageSize());
        final List<ModelDto> dtos = modelPage.getContent().stream()
                .map(model -> ModelDto.from(model, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return PaginationLinks.emptyPage(
                    uriInfo, paging.getPage(), paging.getPageSize(), modelPage.getTotalItems());
        }
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<ModelDto>>(dtos) {})
                .header("X-Total-Count", modelPage.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) modelPage.getTotalItems());
        return builder.build();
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

    public Response approveModelIfRequested(
            final long modelId, final boolean validated, final long actingAdminId, final UriInfo uriInfo) {
        requireModel(modelId);
        if (validated) {
            adminService.validateCatalogEntry(modelId, actingAdminId);
        }
        return Response.ok(toDto(requireModel(modelId), uriInfo)).build();
    }

    /** Admin {@code DELETE /models/{id}}: catalog rejection → {@code 204}. */
    public Response rejectModelById(final long modelId, final long actingAdminId) {
        requireModel(modelId);
        adminService.rejectCatalogEntry(modelId, actingAdminId);
        return Response.noContent().build();
    }

    /**
     * {@code excludeCarId} must be a car the viewer can read ({@code GET /cars/{id}} rules): a hidden car gets
     * the same 404 as a missing one, so its existence and model do not leak.
     */
    public Response priceInsightResponse(
            final long modelId,
            final Long excludeCarId,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        requireModel(modelId);
        if (excludeCarId == null) {
            return Response.noContent().build();
        }
        final Car car = carResourceAccess.requireViewableCar(excludeCarId, viewer);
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
}
