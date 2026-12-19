DO $$
DECLARE
    target RECORD;
    existing_name TEXT;
BEGIN
    FOR target IN
        SELECT *
        FROM (VALUES ('users', 'profile_picture_id', 'users_profile_picture_id_unique'),
                     ('users', 'license_file_id', 'users_license_file_id_unique'),
                     ('users', 'identity_file_id', 'users_identity_file_id_unique'),
                     ('cars', 'insurance_file_id', 'cars_insurance_file_id_unique'),
                     ('reservations', 'payment_receipt_file_id', 'reservations_payment_receipt_file_id_unique'),
                     ('reservations', 'payment_refund_receipt_file_id',
                      'reservations_payment_refund_receipt_file_id_unique'),
                     ('reservation_messages', 'attachment_file_id', 'reservation_messages_attachment_file_id_unique'))
            AS t(table_name, column_name, constraint_name)
    LOOP
        SELECT c.conname
        INTO existing_name
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'u'
          AND c.conrelid = format('%I', target.table_name)::regclass
          AND array_length(c.conkey, 1) = 1
          AND a.attname = target.column_name
        ORDER BY (c.conname = target.constraint_name) DESC
        LIMIT 1;

        IF existing_name IS NULL THEN
            EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I UNIQUE (%I)',
                    target.table_name, target.constraint_name, target.column_name);
        ELSIF existing_name <> target.constraint_name THEN
            EXECUTE format('ALTER TABLE %I RENAME CONSTRAINT %I TO %I',
                    target.table_name, existing_name, target.constraint_name);
        END IF;
    END LOOP;
END $$;
