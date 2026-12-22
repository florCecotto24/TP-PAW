UPDATE cars
SET status = 'lack_doc',
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE model_id IS NULL
  AND status IN ('active', 'unavailable');
