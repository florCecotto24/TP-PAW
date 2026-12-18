-- The app stores every email lower-cased (EmailNormalizer), but only the Java code enforced it, so
-- UNIQUE (email) still told 'Ana@x.com' and 'ana@x.com' apart. With this CHECK the database enforces
-- it too, and the existing UNIQUE becomes case-insensitive in practice.
-- Structural change only (no data migration in the same script): every write path already lower-cases
-- the email and the production dump has no upper-case emails, so the constraint applies as is. If some
-- database did hold one, this migration fails and nothing changes; that row would need its own data
-- migration before this one.
ALTER TABLE users
    ADD CONSTRAINT users_email_lowercase_chk CHECK (email = LOWER(email));
