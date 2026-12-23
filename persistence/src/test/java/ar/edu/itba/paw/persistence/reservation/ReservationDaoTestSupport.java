package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** The owner, rider and car every reservation DAO test books with, and the SQL fixtures of their rows. */
abstract class ReservationDaoTestSupport extends DaoIntegrationTestSupport {

    @PersistenceContext
    EntityManager em;

    long ownerId;
    long riderId;
    long carId;

    @BeforeEach
    void seedCatalog() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "owner-r@test.com", "Owner", "Test");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rider-r@test.com", "Rider", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "owner-r@test.com");
        riderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rider-r@test.com");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "BrandX", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "BrandX");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "ModelX", true, "HATCHBACK");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "ModelX");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, "
                        + "model_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                ownerId, "RES001", "MANUAL", "GASOLINE", "active", modelId, now, now);
        carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "RES001");
    }

    long insertReservation(
            final String statusLower,
            final boolean refundRequired,
            final Long receiptFileId,
            final OffsetDateTime refundDeadline) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at, payment_refund_required, "
                        + "payment_refund_receipt_file_id, refund_proof_deadline_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                riderId, carId,
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                statusLower, new BigDecimal("100.00"),
                now, now,
                refundRequired,
                receiptFileId,
                refundDeadline);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM reservations WHERE car_id = ?", Long.class, carId);
    }

    /**
     * Seeds a reservation row via JDBC so arrange never exercises {@link ReservationDao#createReservationForCar}.
     */
    long insertDatedReservation(
            final String statusLower,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final OffsetDateTime paymentProofDeadlineAt,
            final Long paymentReceiptFileId) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at, payment_proof_deadline_at, "
                        + "payment_receipt_file_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                riderId,
                carId,
                toTimestamp(startDate),
                toTimestamp(endDate),
                statusLower,
                new BigDecimal("100.00"),
                toTimestamp(now),
                toTimestamp(now),
                paymentProofDeadlineAt == null ? null : toTimestamp(paymentProofDeadlineAt),
                paymentReceiptFileId);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM reservations WHERE car_id = ?", Long.class, carId);
    }

    long insertStoredFile(final String name) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                ownerId, name, "application/pdf", new byte[] { 1, 2, 3 }, 3L, OffsetDateTime.now(ZoneOffset.UTC));
        return jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = ?", Long.class, name);
    }

    void insertReview(final long reservationId, final boolean madeByRider) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating) "
                        + "VALUES (?, ?, ?, ?, ?)",
                reservationId, madeByRider, carId, OffsetDateTime.now(ZoneOffset.UTC), 5);
    }

    static Timestamp toTimestamp(final OffsetDateTime value) {
        return Timestamp.from(value.toInstant());
    }

    String statusOf(final long reservationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, reservationId);
    }
    /** A PENDING, receipt-less reservation already loaded into the persistence context. */
    long loadedPendingReservation() {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.plusDays(1), null);
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    long overduePendingReservation(final Long receiptId, final OffsetDateTime now) {
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.minusHours(1), receiptId);
        em.flush();
        em.clear();
        return reservationId;
    }
}
