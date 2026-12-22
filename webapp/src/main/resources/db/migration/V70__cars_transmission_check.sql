-- NOT VALID: checks the rows written from now on, so an old row cannot stop a deploy.
ALTER TABLE cars
    ADD CONSTRAINT cars_transmission_check CHECK (transmission IN ('MANUAL', 'AUTOMATIC', 'SEMI_AUTOMATIC')) NOT VALID;
