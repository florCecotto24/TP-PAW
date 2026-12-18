DELETE FROM email_verification_codes;

ALTER TABLE email_verification_codes
    ALTER COLUMN code TYPE VARCHAR(64);
