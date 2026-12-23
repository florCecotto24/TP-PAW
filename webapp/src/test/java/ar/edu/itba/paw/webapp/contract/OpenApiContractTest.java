package ar.edu.itba.paw.webapp.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.beans.BeanInfo;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.ws.rs.Produces;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.mockito.Mockito;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.JacksonConfig;
import ar.edu.itba.paw.webapp.controller.reservation.ReservationMessageAttachmentController;
import ar.edu.itba.paw.webapp.dto.rest.ApiIndexDto;
import ar.edu.itba.paw.webapp.dto.rest.BookableSegmentDto;
import ar.edu.itba.paw.webapp.dto.rest.CarDto;
import ar.edu.itba.paw.webapp.dto.rest.CarSummaryDto;
import ar.edu.itba.paw.webapp.dto.rest.CatalogApprovalDto;
import ar.edu.itba.paw.webapp.dto.rest.ClientConfigDto;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.dto.rest.ApiIndexLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.AvailabilityLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.BrandLinksDto;
import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;
import ar.edu.itba.paw.webapp.dto.rest.CarEarningsDto;
import ar.edu.itba.paw.webapp.dto.rest.CarEarningsLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.CarLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.FavoriteLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.ModelLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.NeighborhoodLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.PictureLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.PriceMarketInsightLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.ReviewLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.SelfLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.MessageLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.ReservationLinksDto;
import ar.edu.itba.paw.webapp.dto.rest.UserLinksDto;
import ar.edu.itba.paw.models.util.media.ChatAttachmentKind;
import ar.edu.itba.paw.webapp.dto.rest.MessageAttachmentDto;
import ar.edu.itba.paw.webapp.dto.rest.MessageDto;
import ar.edu.itba.paw.webapp.dto.rest.ReservationDto;
import ar.edu.itba.paw.webapp.dto.rest.ReservationSummaryDto;
import ar.edu.itba.paw.webapp.dto.rest.UserContactDto;
import ar.edu.itba.paw.webapp.dto.rest.UserDto;
import ar.edu.itba.paw.webapp.dto.rest.UserPrivateDto;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.form.reservation.ReservationCreateForm;
import ar.edu.itba.paw.webapp.form.reservation.ReservationMessagePatchForm;
import ar.edu.itba.paw.webapp.form.reservation.ReservationPatchForm;
import ar.edu.itba.paw.webapp.form.user.UserCreateForm;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.support.ReservationRestEnums;

/**
 * Contract tests: REST wire format and forms vs {@code openapi.yaml}.
 * No database, no Jersey container, no service mocks.
 */
class OpenApiContractTest {

    private static String openapiYaml;
    private static ObjectMapper objectMapper;

    @BeforeAll
    static void loadContract() {
        openapiYaml = OpenApiContractSupport.loadOpenApiYaml();
        objectMapper = new JacksonConfig().objectMapper();
    }

    @Test
    void testReservationStatusEnumMatchesOpenApi() {
        // 1.Arrange
        final Set<String> spec = OpenApiContractSupport.enumValues(openapiYaml, "ReservationStatus");

        // 2.Act
        final Set<String> domain = Arrays.stream(Reservation.Status.values())
                .map(s -> s.name().toLowerCase())
                .collect(Collectors.toSet());

        // 3.Assert
        assertEquals(spec, domain);
    }

    private static Set<String> documentedReservationStatuses() {
        return OpenApiContractSupport.enumValues(openapiYaml, "ReservationStatus");
    }

    @ParameterizedTest
    @MethodSource("documentedReservationStatuses")
    void testReservationRestEnumsRoundTripOpenApiValues(final String documented) {
        // 1.Arrange / 2.Act
        final String roundTrip = ReservationRestEnums.toRestName(ReservationRestEnums.parseStatus(documented));

        // 3.Assert
        assertEquals(documented, roundTrip);
    }

    @Test
    void testCarEarningsDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final CarEarningsSummary summary = CarEarningsSummary.builder()
                .totalEarnings(new BigDecimal("15000.00"))
                .pendingEarnings(new BigDecimal("5000.00"))
                .totalDaysRented(6L)
                .reservationsThisMonth(2L)
                .pendingReservations(1L)
                .acceptedReservations(1L)
                .finishedReservations(1L)
                .build();
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(inv -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        final CarEarningsDto dto = CarEarningsDto.from(summary, 42L, uriInfo);
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "CarEarningsDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testCarEarningsEndpointIsDocumented() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/cars/{id}/earnings", "get");

        // 3.Assert
        assertEquals(Set.of("200", "401", "403", "404"), statuses);
    }

    @Test
    void testCarSummaryDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final CarSummaryDto dto = sampleCarSummaryDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "CarSummaryDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testCarDtoFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "CarDto");

        // 2.Act
        final Set<String> dtoProps = beanPropertyNames(CarDto.class);

        // 3.Assert
        assertEquals(specProps, dtoProps);
    }

    @Test
    void testReservationSummaryDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ReservationSummaryDto dto = sampleReservationSummaryDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ReservationSummaryDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testReservationDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ReservationDto dto = sampleReservationDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ReservationDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testMessageDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final MessageDto dto = sampleMessageDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "MessageDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testErrorDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ErrorDto dto = ErrorDto.of(403, "forbidden", "Not allowed");
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ErrorDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
        assertEquals(VndMediaType.ERROR_V1_JSON, ErrorDto.mediaType());
    }

    @Test
    void testValidationErrorDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ValidationErrorDto dto = new ValidationErrorDto();
        dto.setMessage("Validation failed.");
        final ValidationErrorDto.FieldError field = new ValidationErrorDto.FieldError();
        field.setField("email");
        field.setMessage("invalid");
        dto.setErrors(List.of(field));
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ValidationErrorDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
        assertEquals(VndMediaType.VALIDATION_ERROR_V1_JSON, ValidationErrorDto.mediaType());
    }

    @Test
    void testReservationCreateFormFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "ReservationCreateDto");
        final Set<String> required = OpenApiContractSupport.schemaRequired(openapiYaml, "ReservationCreateDto");
        final String json = """
                {"carUri":"/cars/1","availabilityUri":"/cars/1/availabilities/2",\
                "startDate":"2026-06-01T10:00:00Z","endDate":"2026-06-05T18:00:00Z"}\
                """;

        // 2.Act
        final Set<String> formProps = beanPropertyNames(ReservationCreateForm.class);
        final ReservationCreateForm parsed = objectMapper.readValue(json, ReservationCreateForm.class);

        // 3.Assert
        assertEquals(specProps, formProps);
        for (final String field : required) {
            assertTrue(beanPropertyPresent(parsed, field), "missing required field: " + field);
        }
    }

    @Test
    void testReservationPatchFormFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "ReservationPatchDto");

        // 2.Act
        final Set<String> formProps = beanPropertyNames(ReservationPatchForm.class);

        // 3.Assert
        assertEquals(specProps, formProps);
    }

    @Test
    void testReservationMessagePatchFormFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "MessagePatchDto");

        // 2.Act
        final Set<String> formProps = beanPropertyNames(ReservationMessagePatchForm.class);

        // 3.Assert
        assertEquals(specProps, formProps);
    }

    @Test
    void testPublicUserDtoFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "UserDto");

        // 2.Act
        final Set<String> dtoProps = beanPropertyNames(UserDto.class);

        // 3.Assert
        assertEquals(specProps, dtoProps);
    }

    @Test
    void testUserPrivateDtoFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "UserPrivateDto");

        // 2.Act
        final Set<String> dtoProps = beanPropertyNames(UserPrivateDto.class);

        // 3.Assert
        assertEquals(specProps, dtoProps);
    }

    @Test
    void testDeletedUserContactJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final UserContactDto dto = sampleDeletedUserContactDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "UserContactDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testUserContactEmailIsNullable() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final String email = OpenApiContractSupport.schemaPropertyLine(
                openapiYaml, "UserContactDto", "email");

        // 3.Assert
        assertTrue(email.contains("nullable: true"), email);
    }

    @Test
    void testUserGetDocumentsTheContactDenials() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/users/{id}", "get");

        // 3.Assert
        assertEquals(Set.of("200", "401", "403", "404"), statuses);
    }

    @Test
    void testUserPatchDocumentsTheQuota() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/users/{id}", "patch");

        // 3.Assert
        assertTrue(statuses.contains("429"), statuses::toString);
    }

    @Test
    void testUserDeleteDocumentsDeletionConflict() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/users/{id}", "delete");

        // 3.Assert
        assertTrue(statuses.containsAll(Set.of("204", "409")), statuses::toString);
    }

    @Test
    void testBookableSegmentDtoFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "BookableSegmentDto");

        // 2.Act
        final Set<String> dtoProps = beanPropertyNames(BookableSegmentDto.class);

        // 3.Assert
        assertEquals(specProps, dtoProps);
        assertTrue(dtoProps.contains("links"));
        assertTrue(!dtoProps.contains("neighborhoodId"));
    }

    @Test
    void testReviewCreateDocumentsReservationUriMultipart() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act / 3.Assert
        assertTrue(openapiYaml.contains("required: [reservationUri]"));
        assertTrue(openapiYaml.contains("description: URN canónica de la reserva (`links.self`)."));
    }

    @Test
    void testAvailabilityCreationDocumentsTheCreatedRowAndItsConflicts() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/cars/{id}/availabilities", "post");

        // 3.Assert
        assertTrue(statuses.containsAll(Set.of("201", "400", "409")));
    }

    @Test
    void testUserCreateFormFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> specProps = OpenApiContractSupport.schemaProperties(openapiYaml, "UserCreateDto");

        // 2.Act
        final Set<String> formProps = beanPropertyNames(UserCreateForm.class);

        // 3.Assert
        assertEquals(specProps, formProps);
    }

    @Test
    void testUserCreationDocumentsTheUserAndTheTwoCodeRequestMimes() {
        // 1.Arrange
        final String block = usersPostBlock();

        // 2.Act
        final Set<String> types = OpenApiContractSupport.vendorJsonMediaTypes(block);

        // 3.Assert — the new account, the user it answers, the two code requests and the error type of the 409.
        assertEquals(Set.of(VndMediaType.USER_CREATE_V1_JSON, VndMediaType.USER_V1_JSON,
                VndMediaType.USER_PASSWORD_RESET_V1_JSON, VndMediaType.USER_VERIFICATION_CODE_V1_JSON,
                VndMediaType.ERROR_V1_JSON), types);
    }

    @Test
    void testUserCreationDocumentsTheNoContentOfACodeRequest() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/users", "post");

        // 3.Assert
        assertTrue(statuses.contains("204"), () -> "POST /users must document the 204 of a code request");
    }

    @Test
    void testUserPatchFormFieldsAreSubsetOfOpenApi() throws Exception {
        // 1.Arrange
        final Set<String> spec = OpenApiContractSupport.schemaProperties(openapiYaml, "UserPatchDto");

        // 2.Act
        final Set<String> form = beanPropertyNames(UserPatchForm.class);
        final Set<String> extra = form.stream().filter(f -> !spec.contains(f)).collect(Collectors.toSet());

        // 3.Assert
        assertTrue(extra.isEmpty(), () -> "form fields not in openapi: " + extra);
    }

    @Test
    void testCredentialEndpointsAreNotDocumented() {
        // 1.Arrange — the OTP requests are POST /users bodies, not resources of their own.
        final Pattern credentialPath = Pattern.compile(
                "^  /(users/\\{id\\}/)?credentials:", Pattern.MULTILINE);

        // 2.Act
        final boolean documented = credentialPath.matcher(openapiYaml).find();

        // 3.Assert
        assertFalse(documented, "the codes are asked for with POST /users, not with a credentials resource");
    }

    @Test
    void testAdminUsersCollectionDocumentsUserPrivateMime() {
        // 1.Arrange — the admin roster of GET /users is the private representation.
        final String block = usersGetBlock();

        // 2.Act
        final boolean privateList = block.contains(VndMediaType.USER_PRIVATE_LIST_V1_JSON)
                && block.contains("items: { $ref: \"#/components/schemas/UserPrivateDto\" }");

        // 3.Assert
        assertTrue(privateList, "GET /users must list UserPrivateDto items as " + VndMediaType.USER_PRIVATE_LIST_V1_JSON);
    }

    @Test
    void testUsersCollectionHasNoPublicRepresentation() {
        // 1.Arrange — the list is the admin roster: a public one would tell anyone which emails have accounts.
        final String block = usersGetBlock();

        // 2.Act
        final boolean publicList = block.contains(VndMediaType.USER_V1_JSON + ":");

        // 3.Assert
        assertFalse(publicList, "GET /users must not document " + VndMediaType.USER_V1_JSON);
    }

    private static String usersPostBlock() {
        final Matcher post = Pattern.compile(
                "^  /users:\\R[\\s\\S]*?^    post:\\R([\\s\\S]*?)^    delete:", Pattern.MULTILINE)
                .matcher(openapiYaml);
        assertTrue(post.find(), "POST /users must be documented in openapi.yaml");
        return post.group(1);
    }

    private static String usersGetBlock() {
        final Matcher get = Pattern.compile(
                "^  /users:\\R    get:\\R([\\s\\S]*?)^    post:", Pattern.MULTILINE)
                .matcher(openapiYaml);
        assertTrue(get.find(), "GET /users must be documented in openapi.yaml");
        return get.group(1);
    }

    @Test
    void testVndMediaTypesAreDeclaredInOpenApi() {
        // 1.Arrange
        final Set<String> inSpec = OpenApiContractSupport.vendorJsonMediaTypes(openapiYaml);
        final Set<String> inCode = Set.of(
                VndMediaType.API_V1_JSON,
                VndMediaType.USER_V1_JSON,
                VndMediaType.USER_CREATE_V1_JSON,
                VndMediaType.FAVORITE_V1_JSON,
                VndMediaType.FAVORITE_LIST_V1_JSON,
                VndMediaType.USER_PRIVATE_V1_JSON,
                VndMediaType.USER_PRIVATE_LIST_V1_JSON,
                VndMediaType.USER_CONTACT_V1_JSON,
                VndMediaType.CAR_SUMMARY_V1_JSON,
                VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
                VndMediaType.CAR_V1_JSON,
                VndMediaType.CAR_PRIVATE_V1_JSON,
                VndMediaType.CAR_PRIVATE_LIST_V1_JSON,
                VndMediaType.CAR_EARNINGS_V1_JSON,
                VndMediaType.AVAILABILITY_V1_JSON,
                VndMediaType.AVAILABILITY_LIST_V1_JSON,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                VndMediaType.BRAND_V1_JSON,
                VndMediaType.BRAND_LIST_V1_JSON,
                VndMediaType.MODEL_V1_JSON,
                VndMediaType.MODEL_LIST_V1_JSON,
                VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON,
                VndMediaType.NEIGHBORHOOD_V1_JSON,
                VndMediaType.NEIGHBORHOOD_LIST_V1_JSON,
                VndMediaType.RESERVATION_SUMMARY_V1_JSON,
                VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON,
                VndMediaType.RESERVATION_V1_JSON,
                VndMediaType.RESERVATION_CREATE_V1_JSON,
                VndMediaType.MESSAGE_V1_JSON,
                VndMediaType.MESSAGE_LIST_V1_JSON,
                VndMediaType.REVIEW_V1_JSON,
                VndMediaType.REVIEW_LIST_V1_JSON,
                VndMediaType.PICTURE_V1_JSON,
                VndMediaType.PICTURE_LIST_V1_JSON,
                VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON,
                VndMediaType.ERROR_V1_JSON,
                VndMediaType.VALIDATION_ERROR_V1_JSON);

        // 2.Act
        final Set<String> missing = diff(inCode, inSpec);

        // 3.Assert
        assertTrue(missing.isEmpty(), () -> "openapi missing MIME types: " + missing);
    }

    @ParameterizedTest
    @CsvSource({
        "pageSize,               maximum, 100",
        "pageSize,               default, 8",
        "pageSizeBrowse,         default, 8",
        "pageSizeReviews,        default, 6",
        "pageSizeAvailabilities, default, 4",
        "pageSizePictures,       default, 8",
        "pageSizeMessages,       default, 50"
    })
    void testPageSizeParametersMatchPaginationPolicy(final String parameter, final String field, final int expected) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final int documented = OpenApiContractSupport.parameterSchemaInt(openapiYaml, parameter, field);

        // 3.Assert
        assertEquals(expected, documented);
    }

    @Test
    void testUsersIdHasNoPutOperation() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act / 3.Assert
        assertThrows(
                IllegalArgumentException.class,
                () -> OpenApiContractSupport.operationResponseStatusCodes(openapiYaml, "/users/{id}", "put"));
    }

    @Test
    void testAvailabilityUpdateDocumentsPatch() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> patchStatuses = OpenApiContractSupport.operationResponseStatusCodes(
                openapiYaml, "/cars/{id}/availabilities/{availabilityId}", "patch");

        // 3.Assert
        assertTrue(patchStatuses.contains("200"));
    }

    @Test
    void testAvailabilityPatchBodyRequiresNoField() {
        // 1.Arrange
        final Matcher schema = Pattern.compile(
                "^    AvailabilityPatchDto:\\R((?:      .*\\R)+)", Pattern.MULTILINE).matcher(openapiYaml);

        // 2.Act
        final boolean documented = schema.find();

        // 3.Assert
        assertTrue(documented);
        assertFalse(schema.group(1).contains("required:"));
    }

    @Test
    void testAvailabilityCreationLeavesTheHandoverTimesOptional() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> required = OpenApiContractSupport.schemaRequired(openapiYaml, "AvailabilityCreateDto");

        // 3.Assert
        assertEquals(Set.of("startDate", "endDate", "dayPrice", "startPointStreet", "neighborhoodUri"), required);
    }

    @Test
    void testAvailabilityHasNoPutOperation() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act / 3.Assert
        assertThrows(
                IllegalArgumentException.class,
                () -> OpenApiContractSupport.operationResponseStatusCodes(
                        openapiYaml, "/cars/{id}/availabilities/{availabilityId}", "put"));
    }

    @Test
    void testChatAttachmentDocumentsEveryTypeItServes() throws Exception {
        // 1.Arrange
        final String[] served = ReservationMessageAttachmentController.class
                .getMethod("download", long.class, long.class, Request.class)
                .getAnnotation(Produces.class)
                .value();
        final Matcher response = Pattern.compile(
                "^    BinaryFile:\\R((?:      .*\\R)+)", Pattern.MULTILINE).matcher(openapiYaml);
        assertTrue(response.find());

        // 2.Act
        final List<String> undocumented = Arrays.stream(served)
                .filter(type -> !response.group(1).contains("        " + type + ":"))
                .toList();

        // 3.Assert
        assertEquals(List.of(), undocumented);
    }

    @Test
    void testCatalogApprovalDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final CatalogApprovalDto dto = new CatalogApprovalDto();
        dto.setValidated(true);
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "CatalogApprovalDto");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testValidationErrorResponseUsesValidationErrorMime() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final boolean specDeclaresMime =
                openapiYaml.contains("application/vnd.paw.validation-error.v1+json");

        // 3.Assert
        assertTrue(specDeclaresMime, "openapi ValidationError response must use validation-error MIME");
        assertEquals(VndMediaType.VALIDATION_ERROR_V1_JSON, ValidationErrorDto.mediaType());
    }

    @Test
    void testApiIndexDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ApiIndexDto dto = sampleApiIndexDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ApiIndex");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
        assertTrue(dto.getResources().get("cars").getQueryParams().contains("page"));
    }

    @Test
    void testClientConfigDtoJsonFieldsMatchOpenApi() throws Exception {
        // 1.Arrange
        final ClientConfigDto dto = sampleClientConfigDto();
        final Set<String> expected = OpenApiContractSupport.schemaProperties(openapiYaml, "ClientConfig");

        // 2.Act
        final Set<String> wire = OpenApiContractSupport.jsonFieldNames(
                objectMapper.writeValueAsString(dto), objectMapper);

        // 3.Assert
        assertEquals(expected, wire);
    }

    @Test
    void testLinksSchemaDocumentsBlockedOverdueReservationRel() {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> props = OpenApiContractSupport.schemaProperties(openapiYaml, "UserLinks");

        // 3.Assert
        assertTrue(props.contains("self"));
        assertTrue(props.contains("blocked-overdue-reservation"));
    }

    /** Each typed links class and the openapi.yaml schema that documents it. */
    private static Stream<Arguments> linksClasses() {
        return Stream.of(
                Arguments.of(SelfLinksDto.class, "SelfLinks"),
                Arguments.of(ApiIndexLinksDto.class, "ApiIndexLinks"),
                Arguments.of(CarLinksDto.class, "CarLinks"),
                Arguments.of(CarEarningsLinksDto.class, "CarEarningsLinks"),
                Arguments.of(ReservationLinksDto.class, "ReservationLinks"),
                Arguments.of(UserLinksDto.class, "UserLinks"),
                Arguments.of(AvailabilityLinksDto.class, "AvailabilityLinks"),
                Arguments.of(BrandLinksDto.class, "BrandLinks"),
                Arguments.of(ModelLinksDto.class, "ModelLinks"),
                Arguments.of(MessageLinksDto.class, "MessageLinks"),
                Arguments.of(FavoriteLinksDto.class, "FavoriteLinks"),
                Arguments.of(ReviewLinksDto.class, "ReviewLinks"),
                Arguments.of(NeighborhoodLinksDto.class, "NeighborhoodLinks"),
                Arguments.of(PriceMarketInsightLinksDto.class, "PriceMarketInsightLinks"),
                Arguments.of(PictureLinksDto.class, "PictureLinks"));
    }

    @ParameterizedTest
    @MethodSource("linksClasses")
    void testEveryLinksClassAnnouncesTheRelationsOfItsSchema(final Class<?> linksClass, final String schema) {
        // 1.Arrange
        final Set<String> documented = OpenApiContractSupport.schemaProperties(openapiYaml, schema);

        // 2.Act
        final Set<String> wire = objectMapper.getSerializationConfig()
                .introspect(objectMapper.constructType(linksClass))
                .findProperties().stream()
                .map(BeanPropertyDefinition::getName)
                .collect(Collectors.toSet());

        // 3.Assert — the JSON names Jackson writes are exactly the schema's properties
        assertEquals(documented, wire);
    }

    @Test
    void testLinksSerializationOmitsNullRelatedHrefs() throws Exception {
        // 1.Arrange
        final CarLinksDto links = CarLinksDto.ofSelf("/cars/1")
                .withModel(null)
                .withBrand(null)
                .withOwner("/users/2");

        // 2.Act
        final String json = objectMapper.writeValueAsString(Map.of("links", links));

        // 3.Assert
        assertTrue(!json.contains(":null"), () -> "links must not serialize null values: " + json);
        assertTrue(!json.contains("/null"), () -> "links must not contain /null segments: " + json);
        assertTrue(json.contains("\"owner\""));
    }

    @ParameterizedTest
    @CsvSource({
        "url: /paw-2026a-08/api, true",
        "url: /api,              true",
        "/webapp/api,            false"
    })
    void testOpenApiServersDocumentApiMount(final String mount, final boolean expected) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final boolean documented = openapiYaml.contains(mount);

        // 3.Assert
        assertEquals(expected, documented);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/models", "/models/{modelId}"})
    void testNoModelPathOutsideItsBrandInOpenApi(final String path) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act / 3.Assert
        assertThrows(
                IllegalArgumentException.class,
                () -> OpenApiContractSupport.operationResponseStatusCodes(openapiYaml, path, "get"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"get", "patch"})
    void testCanonicalModelEndpointsDocumented(final String method) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses =
                OpenApiContractSupport.operationResponseStatusCodes(
                        openapiYaml, "/brands/{id}/models/{modelId}", method);

        // 3.Assert
        assertTrue(statuses.contains("200"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/cars/{id}/bookable-segments", "/brands/{id}/models/{modelId}/price-insight"})
    void testPathsWithAnOptionalBodyDocumentBothAnswers(final String path) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(openapiYaml, path, "get");

        // 3.Assert
        assertTrue(statuses.containsAll(Set.of("200", "204")));
    }

    @ParameterizedTest
    @CsvSource({
        "/users/{id}/favorites/{carId},           200",
        "/users/{id}/favorites/{carId},           404",
        "/cars/{id}/pictures/{pictureId},         200",
        "/reservations/{id}/messages/{messageId}, 200"
    })
    void testHateoasUtilityGetEndpointsDocumented(final String path, final String expected) {
        // 1.Arrange — openapiYaml from @BeforeAll

        // 2.Act
        final Set<String> statuses = OpenApiContractSupport.operationResponseStatusCodes(openapiYaml, path, "get");

        // 3.Assert
        assertTrue(statuses.contains(expected));
    }

    @Test
    void testOneLineTextsWithAColonAreQuotedSoTheFileStaysValidYaml() {
        // 1.Arrange — a plain YAML value cannot contain ": "
        final Pattern plainWithColon = Pattern.compile("^\\s+(?:description|summary): (?![\"'>|{]).*: .*$");

        // 2.Act
        final List<String> broken = openapiYaml.lines()
                .filter(line -> plainWithColon.matcher(line).matches())
                .collect(Collectors.toList());

        // 3.Assert
        assertEquals(List.of(), broken);
    }

    @Test
    void testEveryOperationThatNeedsASessionDocumentsUnauthorized() {
        // 1.Arrange
        final Map<String, String> operations = OpenApiContractSupport.operations(openapiYaml);

        // 2.Act
        final List<String> missing = operations.entrySet().stream()
                .filter(operation -> !operation.getValue().contains("security: []")
                        && !operation.getValue().contains("- {}"))
                .filter(operation -> !operation.getValue().contains("\"401\":"))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        // 3.Assert
        assertEquals(List.of(), missing);
    }

    @Test
    void testEveryOperationWithABodyDocumentsUnsupportedMediaType() {
        // 1.Arrange
        final Map<String, String> operations = OpenApiContractSupport.operations(openapiYaml);

        // 2.Act
        final List<String> missing = operations.entrySet().stream()
                .filter(operation -> operation.getValue().contains("requestBody:"))
                .filter(operation -> !operation.getValue().contains("\"415\":"))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        // 3.Assert
        assertEquals(List.of(), missing);
    }

    private static ApiIndexDto sampleApiIndexDto() {
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/webapp/api/"));
        return ApiIndexDto.from(uriInfo);
    }

    private static ClientConfigDto sampleClientConfigDto() {
        final ClientConfigDto.CarLimits car = new ClientConfigDto.CarLimits();
        car.setBrandMinLength(2);
        car.setBrandMaxLength(30);
        car.setModelMaxLength(30);
        car.setPlateMinLength(6);
        car.setPlateMaxLength(10);
        car.setDescriptionMaxLength(200);
        car.setYearMin(1886);
        car.setGalleryMaxItems(8);

        final ClientConfigDto.UploadLimits upload = new ClientConfigDto.UploadLimits();
        upload.setMaxImageMegabytes(20);
        upload.setMaxCarGalleryVideoMegabytes(25);
        upload.setMaxProfileDocumentMegabytes(5);
        upload.setMaxPaymentReceiptMegabytes(5);

        final ClientConfigDto.MoneyLimits money = new ClientConfigDto.MoneyLimits();
        money.setCurrency("ARS");
        money.setFormatLocale("es-AR");

        final ClientConfigDto.UserLimits user = new ClientConfigDto.UserLimits();
        user.setDisplayNamePartMaxLength(50);
        user.setProfileAboutMaxLength(500);
        user.setRegistrationPasswordMinLength(8);
        user.setRegistrationPasswordMaxLength(72);
        user.setRegistrationEmailMaxLength(50);
        user.setProfilePhoneMaxLength(20);
        user.setOtpCodeTtlMinutes(5);

        final ClientConfigDto.ChatLimits chat = new ClientConfigDto.ChatLimits();
        chat.setMaxAttachmentMegabytes(25);
        chat.setMessageMaxLength(1000);
        chat.setHistoryPageSize(12);

        final ClientConfigDto.ReviewLimits review = new ClientConfigDto.ReviewLimits();
        review.setCommentMaxLength(200);
        review.setAutoSkipDays(15);

        final ClientConfigDto.ListingLimits listing = new ClientConfigDto.ListingLimits();
        listing.setPricePerDayMin(new BigDecimal("0.01"));
        listing.setAddressStreetMaxLength(250);
        listing.setAddressNumberMaxLength(10);
        listing.setPricePerDayIntegerDigits(8);
        listing.setPricePerDayFractionDigits(2);

        final ClientConfigDto.PaginationLimits pagination = new ClientConfigDto.PaginationLimits();
        pagination.setDefaultPageSize(8);

        final ClientConfigDto dto = new ClientConfigDto();
        dto.setCbuRequiredDigits(22);
        dto.setMaxBillableDays(30);
        dto.setCar(car);
        dto.setUpload(upload);
        dto.setMoney(money);
        dto.setUser(user);
        dto.setChat(chat);
        dto.setReview(review);
        dto.setListing(listing);
        dto.setPagination(pagination);
        return dto;
    }

    private static CarSummaryDto sampleCarSummaryDto() {
        final CarSummaryDto dto = new CarSummaryDto();
        dto.setBrandName("Toyota");
        dto.setModelName("Corolla");
        dto.setYear(2019);
        dto.setStatus("active");
        dto.setMinimumRentalDays(2);
        dto.setRatingAvg(new BigDecimal("4.50"));
        dto.setDayPrice(new BigDecimal("12000.00"));
        dto.setPriceMarketPosition("at_market");
        dto.setLinks(CarLinksDto.ofSelf("/cars/10")
                .withOwner("/users/3")
                .withCover("/cars/10/pictures/4"));
        return dto;
    }

    private static ReservationSummaryDto sampleReservationSummaryDto() {
        final ReservationSummaryDto dto = new ReservationSummaryDto();
        dto.setStartDate("2026-06-01T10:00:00+00:00");
        dto.setEndDate("2026-06-05T18:00:00+00:00");
        dto.setStatus("pending");
        dto.setTotalPrice(new BigDecimal("15000.00"));
        dto.setPaymentRefundRequired(false);
        dto.setHasRefundReceipt(false);
        dto.setLinks(ReservationLinksDto.ofSelf("/reservations/1")
                .withCar("/cars/10")
                .withMessages("/reservations/1/messages")
                .withReviews("/reviews?reservation=/reservations/1"));
        return dto;
    }

    private static ReservationDto sampleReservationDto() {
        final ReservationDto dto = new ReservationDto();
        dto.setStartDate("2026-06-01T10:00:00+00:00");
        dto.setEndDate("2026-06-05T18:00:00+00:00");
        dto.setStatus("pending");
        dto.setTotalPrice(new BigDecimal("15000.00"));
        dto.setCarReturned(false);
        dto.setPaymentProofDeadlineAt(null);
        dto.setRefundProofDeadlineAt(null);
        dto.setPaymentRefundRequired(false);
        dto.setHasPaymentReceipt(false);
        dto.setHasRefundReceipt(false);
        dto.setCreatedAt("2026-06-01T09:00:00+00:00");
        dto.setLinks(ReservationLinksDto.ofSelf("/reservations/1")
                .withCar("/cars/10")
                .withRider("/users/2")
                .withOwner("/users/3")
                .withMessages("/reservations/1/messages")
                .withReviews("/reviews?reservation=/reservations/1")
                .withPaymentReceipt("/reservations/1/payment-receipt")
                .withRefundReceipt("/reservations/1/refund-receipt"));
        return dto;
    }

    private static MessageDto sampleMessageDto() {
        final MessageDto dto = new MessageDto();
        dto.setBody("hello");
        dto.setCreatedAt("2026-06-02T15:30:00+00:00");
        dto.setSeen(false);
        dto.setHasAttachment(true);
        final MessageAttachmentDto attachment = new MessageAttachmentDto();
        attachment.setFileName("comprobante.pdf");
        attachment.setContentType("application/pdf");
        attachment.setSizeBytes(2048L);
        attachment.setKind(ChatAttachmentKind.PDF);
        dto.setAttachment(attachment);
        dto.setLinks(MessageLinksDto.ofSelf("/reservations/1/messages/9")
                .withReservation("/reservations/1")
                .withSender("/users/2")
                .withAttachment("/reservations/1/messages/9/attachment"));
        return dto;
    }

    /** A deleted user as {@code UserContactDto.from} leaves it: no email, no phone. */
    private static UserContactDto sampleDeletedUserContactDto() {
        final UserContactDto dto = new UserContactDto();
        dto.setForename("Deleted");
        dto.setSurname("user");
        dto.setEmail(null);
        dto.setPhoneNumber(null);
        dto.setDeleted(true);
        dto.setLinks(UserLinksDto.ofSelf("http://localhost/paw-2026a-08/api/users/42"));
        return dto;
    }

    private static Set<String> beanPropertyNames(final Class<?> type) throws Exception {
        final BeanInfo info = Introspector.getBeanInfo(type, Object.class);
        return Arrays.stream(info.getPropertyDescriptors())
                .map(PropertyDescriptor::getName)
                .collect(Collectors.toSet());
    }

    private static boolean beanPropertyPresent(final Object bean, final String property) throws Exception {
        final BeanInfo info = Introspector.getBeanInfo(bean.getClass(), Object.class);
        for (final PropertyDescriptor pd : info.getPropertyDescriptors()) {
            if (pd.getName().equals(property)) {
                final Object value = pd.getReadMethod().invoke(bean);
                return value != null && (!(value instanceof String s) || !s.isBlank());
            }
        }
        return false;
    }

    private static Set<String> diff(final Set<String> expected, final Set<String> actual) {
        return expected.stream().filter(v -> !actual.contains(v)).collect(Collectors.toSet());
    }
}
