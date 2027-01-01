-- Runs once, when the local PostgreSQL volume is new. One database per service, as in production.
CREATE DATABASE identity;
CREATE DATABASE restaurant;
CREATE DATABASE orders;
CREATE DATABASE payment;
CREATE DATABASE payout;
CREATE DATABASE delivery;
CREATE DATABASE notification;
CREATE DATABASE media;
CREATE DATABASE audit;
