-- Runs once when the MySQL container is created. Flyway creates the tables on application start-up.
CREATE DATABASE IF NOT EXISTS lottery_01;
CREATE DATABASE IF NOT EXISTS lottery_02;
GRANT ALL PRIVILEGES ON lottery.* TO 'lottery'@'%';
GRANT ALL PRIVILEGES ON lottery_01.* TO 'lottery'@'%';
GRANT ALL PRIVILEGES ON lottery_02.* TO 'lottery'@'%';
