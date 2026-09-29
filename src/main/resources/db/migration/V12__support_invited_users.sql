ALTER TABLE users
    ALTER COLUMN password_hash DROP NOT NULL;

ALTER TABLE users
DROP CONSTRAINT ck_users_status;

ALTER TABLE users
    ADD CONSTRAINT ck_users_status
        CHECK (status IN (
                          'INVITED',
                          'ACTIVE',
                          'INACTIVE',
                          'BLOCKED'
            ));