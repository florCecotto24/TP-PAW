-- The app stores every email lower-cased (EmailNormalizer), but only the Java code enforced it, so
-- UNIQUE (email) still told 'Ana@x.com' and 'ana@x.com' apart. With this CHECK the database enforces
-- it too, and the existing UNIQUE becomes case-insensitive in practice. Normalize first so the
-- constraint can be added (the production dump has no upper-case emails, so this changes no rows).
UPDATE users SET email = LOWER(email) WHERE email <> LOWER(email);

ALTER TABLE users
    ADD CONSTRAINT users_email_lowercase_chk CHECK (email = LOWER(email));
