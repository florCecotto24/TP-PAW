package ar.edu.itba.paw.services.user;

/** Housekeeping of the OTP tables: what expired is deleted, because nothing reads it again. */
public interface OtpPurgeService {

    /**
     * Deletes the expired password-reset and email-verification codes and the expired attempt windows,
     * one bulk statement per table, each in its own transaction so none holds locks across tables.
     */
    void purgeExpired();
}
