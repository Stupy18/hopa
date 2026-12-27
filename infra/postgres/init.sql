-- One database per service. Runs only when the volume is empty.
CREATE DATABASE detection;
CREATE DATABASE roadmap;
\connect detection
CREATE EXTENSION IF NOT EXISTS postgis;
\connect roadmap
CREATE EXTENSION IF NOT EXISTS postgis;
