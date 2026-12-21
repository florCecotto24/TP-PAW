-- Whether the reduced copies of an image (image_variants) were already built. Images uploaded since V54 get
-- them on upload; older ones are left unchecked for the scheduled backfill, which builds what applies (none
-- for a small or undecodable image) and marks the row checked so it is not read again.
ALTER TABLE images
    ADD COLUMN IF NOT EXISTS variants_checked BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE images
SET variants_checked = TRUE
WHERE id IN (SELECT image_id FROM image_variants);
