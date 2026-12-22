-- ECRP (Engage Customer Retention Platform) one-time setup: project user + database.
-- The backend creates and updates the tables itself when it starts (Flyway, see db/migration).
-- HOW TO RUN:
--   1. Open this file in MySQL Workbench using your ROOT connection
--   2. Change pick_a_password below to a password you choose
--   3. Click the lightning bolt to execute the whole script

CREATE USER IF NOT EXISTS 'churnpredictor'@'localhost' IDENTIFIED BY 'pick_a_password';

CREATE DATABASE IF NOT EXISTS churnpredictor;

GRANT ALL PRIVILEGES ON churnpredictor.* TO 'churnpredictor'@'localhost';
