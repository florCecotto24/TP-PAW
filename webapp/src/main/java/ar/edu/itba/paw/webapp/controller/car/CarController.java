package ar.edu.itba.paw.webapp.controller.car;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.form.car.CarCreateForm;
import ar.edu.itba.paw.webapp.form.car.CarPatchForm;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.support.CarItemSupport;
import ar.edu.itba.paw.webapp.support.CarListSupport;
import ar.edu.itba.paw.webapp.support.CarPatchSupport;
import ar.edu.itba.paw.webapp.support.CarPublishSupport;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.MultipartUpload;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarPowertrainList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarStatusList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTransmissionList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTypeList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidMinimumRatingList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidPriceMarketList;
import ar.edu.itba.paw.webapp.validation.constraint.common.ValidYearMonth;

/**
 * Cars resource ({@code /cars}, {@code /cars/{id}}).
 * HTTP routing only; list/publish/patch/item binding lives in {@code *Support} helpers.
 */
@Path("/cars")
@Component
public class CarController {

    private final CurrentUserResolver currentUserResolver;
    private final CarListSupport carListSupport;
    private final CarPublishSupport carPublishSupport;
    private final CarPatchSupport carPatchSupport;
    private final CarItemSupport carItemSupport;

    @Context
    private UriInfo uriInfo;

    @Context
    private HttpHeaders httpHeaders;

    @Autowired
    public CarController(
            final CurrentUserResolver currentUserResolver,
            final CarListSupport carListSupport,
            final CarPublishSupport carPublishSupport,
            final CarPatchSupport carPatchSupport,
            final CarItemSupport carItemSupport) {
        this.currentUserResolver = currentUserResolver;
        this.carListSupport = carListSupport;
        this.carPublishSupport = carPublishSupport;
        this.carPatchSupport = carPatchSupport;
        this.carItemSupport = carItemSupport;
    }

    // A single collection whose membership is chosen only by
    // query params, never by the MIME type (see openapi.yaml for the full per-branch breakdown):
    // status without owner (admin catalog filtered by status, admin only; status=all means every
    // status) / owner=<user URN> (that user's active cars, the same for everyone; any other status is
    // for that user or an admin) / similarTo=<car URN> (active
    // cars similar to that one) / favoriteOf=<user URN> (that user's favorites, self or admin only)
    // / neither (public browse, active-only). Accept only picks the representation among the ones each branch offers
    // (car.summary everywhere, car.private only in the admin catalog). Who may use each filter is
    // checked on the query params by @PreAuthorize (CarResourceAccess#canListCars).
    @GET
    @Produces({VndMediaType.CAR_SUMMARY_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON})
    @PreAuthorize("@carResourceAccess.canListCars("
            + "#owner, #similarTo, #favoriteOf, #status, @currentUserResolver.currentPrincipalOrNull())")
    public Response listCars(
            @Context final Request request,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam,
            @QueryParam("q") final String query,
            @P("owner") @QueryParam("owner") final String owner,
            @P("similarTo") @QueryParam("similarTo") final String similarTo,
            @P("favoriteOf") @QueryParam("favoriteOf") final String favoriteOf,
            @QueryParam("category") @ValidCarTypeList final List<String> category,
            @QueryParam("transmission") @ValidCarTransmissionList final List<String> transmission,
            @QueryParam("powertrain") @ValidCarPowertrainList final List<String> powertrain,
            @QueryParam("priceMin") final BigDecimal priceMin,
            @QueryParam("priceMax") final BigDecimal priceMax,
            @QueryParam("priceMarket") @ValidPriceMarketList final List<String> priceMarket,
            @QueryParam("rating") @ValidMinimumRatingList final List<String> rating,
            @QueryParam("neighborhood") final List<String> neighborhood,
            @QueryParam("from") final String from,
            @QueryParam("until") final String until,
            @QueryParam("flexible") @DefaultValue("false") final boolean flexible,
            @QueryParam("flexMonth") @ValidYearMonth final String flexMonth,
            @QueryParam("flexDays") final Integer flexDays,
            @P("status") @QueryParam("status") @ValidCarStatusList final List<String> status,
            @QueryParam("sort") final String sort) {
        return carListSupport.listCars(
                page,
                pageSizeParam,
                query,
                RestUriPaths.optionalId(owner, "users"),
                similarTo,
                favoriteOf,
                category,
                transmission,
                powertrain,
                priceMin,
                priceMax,
                priceMarket,
                rating,
                neighborhood.stream().map(uri -> RestUriPaths.optionalId(uri, "neighborhoods")).filter(Objects::nonNull).toList(),
                from,
                until,
                flexible,
                flexMonth,
                flexDays,
                status,
                sort,
                currentUserResolver.currentPrincipalOrNull(),
                request,
                uriInfo);
    }

    @POST
    @Consumes(VndMediaType.CAR_V1_JSON)
    @Produces(VndMediaType.CAR_PRIVATE_V1_JSON)
    public Response publishCarJson(@NotNull @Valid final CarCreateForm form) throws IOException {
        return carPublishSupport.publishJson(currentUserResolver.requireUserId(), form, uriInfo);
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @MultipartUpload(MultipartUpload.Kind.CAR_PUBLISH)
    @Produces(VndMediaType.CAR_PRIVATE_V1_JSON)
    public Response publishCarMultipart(
            @FormDataParam("car") final InputStream carPart,
            @FormDataParam("pictures") final List<FormDataBodyPart> pictureParts,
            @FormDataParam("insurance") final FormDataBodyPart insurancePart) throws IOException {
        return carPublishSupport.publishMultipart(
                currentUserResolver.requireUserId(), carPart, pictureParts, insurancePart, uriInfo);
    }

    @GET
    @Path("/{id}")
    @Produces({VndMediaType.CAR_SUMMARY_V1_JSON, VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON})
    public Response getCar(@PathParam("id") final long id, @Context final Request request) {
        return carItemSupport.get(
                id, currentUserResolver.currentPrincipalOrNull(), httpHeaders, request, uriInfo);
    }

    @PATCH
    @Path("/{id}")
    @Consumes(VndMediaType.CAR_V1_JSON)
    @Produces(VndMediaType.CAR_PRIVATE_V1_JSON)
    @PreAuthorize("@carResourceAccess.isOwnerOrAdminById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response patchCar(
            @P("id") @PathParam("id") final long id,
            @NotNull @Valid final CarPatchForm patch) {
        return carPatchSupport.apply(
                id,
                patch,
                currentUserResolver.requirePrincipal(),
                uriInfo);
    }

    @DELETE
    @Path("/{id}")
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response deactivateCar(@P("id") @PathParam("id") final long id) {
        return carItemSupport.deactivate(id);
    }
}
