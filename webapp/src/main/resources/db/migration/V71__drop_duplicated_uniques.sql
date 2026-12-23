-- hbm2ddl=update created these two next to reviews_reservation_side_unique and password_reset_codes_user_id_unique.
ALTER TABLE reviews DROP CONSTRAINT IF EXISTS uk50rdduv17x72k6ykhmdvme6i3;
ALTER TABLE password_reset_codes DROP CONSTRAINT IF EXISTS uk_j73il2btclhjqug878qjt9wce;
