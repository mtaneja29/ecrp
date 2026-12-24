-- The login accounts. AccountSetup fills this table when the app starts.
CREATE TABLE users (
    username      VARCHAR(50) PRIMARY KEY,
    password_hash CHAR(60)    NOT NULL, -- a bcrypt hash is always 60 characters
    role          VARCHAR(20) NOT NULL
);
