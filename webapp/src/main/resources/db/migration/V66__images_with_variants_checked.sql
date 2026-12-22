-- The images that already have their reduced copies need no backfill.
UPDATE images
SET variants_checked = TRUE
WHERE id IN (SELECT image_id FROM image_variants);
