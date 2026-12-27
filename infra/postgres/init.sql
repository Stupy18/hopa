-- One database per service. Safe to run again: it only creates what is missing.
SELECT 'CREATE DATABASE detection' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'detection')\gexec
SELECT 'CREATE DATABASE roadmap' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'roadmap')\gexec
SELECT 'CREATE DATABASE report' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'report')\gexec
\connect detection
CREATE EXTENSION IF NOT EXISTS postgis;
\connect roadmap
CREATE EXTENSION IF NOT EXISTS postgis;
