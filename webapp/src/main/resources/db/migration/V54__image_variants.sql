-- Reduced copies of uploaded images (thumb: 320 px, medium: 1024 px on the longest side), generated on
-- upload so cards, avatars and gallery strips stop downloading originals of up to 20 MiB. One row per
-- (image, size); deleted with the image. A size with no row is served from the original (images already
-- smaller than that size, or formats the server cannot decode).
CREATE TABLE IF NOT EXISTS image_variants (
    id BIGSERIAL PRIMARY KEY,
    image_id BIGINT NOT NULL REFERENCES images (id) ON DELETE CASCADE,
    variant_size VARCHAR(16) NOT NULL CHECK (variant_size IN ('THUMB', 'MEDIUM')),
    content_type VARCHAR(50) NOT NULL,
    byte_array BYTEA NOT NULL,
    CONSTRAINT image_variants_image_size_unique UNIQUE (image_id, variant_size)
);
