package ar.edu.itba.paw.webapp.support;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.dto.PublishCarRequest;
import ar.edu.itba.paw.webapp.form.car.CarCreateForm;

/** Maps validated REST {@link CarCreateForm} payloads to {@link PublishCarRequest}. */
@Component
public final class CarCreateRequestSupport {

    private final ModelCatalogSupport modelCatalogSupport;

    @Autowired
    public CarCreateRequestSupport(final ModelCatalogSupport modelCatalogSupport) {
        this.modelCatalogSupport = modelCatalogSupport;
    }

    public PublishCarRequest toPublishRequest(
            final CarCreateForm form,
            final List<GalleryMediaUpload> galleryUploads,
            final String insuranceFilename,
            final String insuranceContentType,
            final byte[] insuranceBytes) {
        return PublishCarRequest.builder()
                .modelId(modelCatalogSupport.optionalModelId(form.getModelUri()))
                .brand(form.getBrandName())
                .model(form.getModelName())
                .type(CarRestEnums.parseType(form.getType()))
                .plate(form.getPlate())
                .year(form.getYear())
                .powertrain(CarRestEnums.parsePowertrain(form.getPowertrain()))
                .transmission(CarRestEnums.parseTransmission(form.getTransmission()))
                .description(form.getDescription())
                .minimumRentalDays(form.getMinimumRentalDays())
                .galleryUploads(galleryUploads)
                .insurance(insuranceFilename, insuranceContentType, insuranceBytes)
                .build();
    }
}
