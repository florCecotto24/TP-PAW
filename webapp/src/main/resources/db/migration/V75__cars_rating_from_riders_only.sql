-- cars.rating_avg comes only from what riders say. V24 copied averages that also counted the review an owner wrote
-- about the rider, and a car kept that figure until a rider reviewed it again.
WITH rider_averages AS (
    SELECT c.id AS car_id, ROUND(AVG(r.rating), 2) AS rating_avg
    FROM cars c
    LEFT JOIN reviews r ON r.car_id = c.id AND r.made_by_rider AND r.rating IS NOT NULL
    GROUP BY c.id
)
UPDATE cars
SET rating_avg = a.rating_avg,
    version = version + 1
FROM rider_averages a
WHERE cars.id = a.car_id
  AND cars.rating_avg IS DISTINCT FROM a.rating_avg;
