DELETE FROM password_reset_codes;

DELETE FROM email_verification_codes;

ALTER TABLE password_reset_codes
    ADD COLUMN salt VARCHAR(32) NOT NULL;

ALTER TABLE email_verification_codes
    ADD COLUMN salt VARCHAR(32) NOT NULL;
