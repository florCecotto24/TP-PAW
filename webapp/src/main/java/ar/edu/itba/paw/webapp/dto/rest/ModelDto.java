package ar.edu.itba.paw.webapp.dto.rest;

import java.util.Locale;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

public final class ModelDto {

    private String name;
    private String type;
    private String brandName;
    private boolean validated;
    private ModelLinksDto links;

    private ModelDto() {
    }

    public static ModelDto from(final CarModel model, final UriInfo uriInfo) {
        final ModelDto dto = new ModelDto();
        dto.name = model.getName();
        dto.type = model.getType().name().toLowerCase(Locale.ROOT);
        dto.brandName = model.getBrand().getName();
        dto.validated = model.isValidated();
        dto.links = ModelLinksDto.ofSelf(
                        RestUriUtils.modelUri(uriInfo, model.getBrandId(), model.getId()).toString())
                .withBrand(RestUriUtils.brandUri(uriInfo, model.getBrandId()).toString())
                .withPriceInsight(
                        RestUriUtils.modelPriceInsightUri(uriInfo, model.getBrandId(), model.getId()).toString());
        return dto;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public String getBrandName() {
        return brandName;
    }

    public boolean isValidated() {
        return validated;
    }

    public ModelLinksDto getLinks() {
        return links;
    }
}
