-- Tables of the first detector.
DROP TABLE IF EXISTS bumps, potholes;

CREATE TABLE IF NOT EXISTS spots (
    id              uuid PRIMARY KEY,
    position        geography(Point, 4326) NOT NULL,
    severity        double precision NOT NULL,
    status          text NOT NULL CHECK (status IN ('CANDIDATE', 'ACTIVE', 'REPAIRED')),
    hits            integer NOT NULL,
    passes          integer NOT NULL,
    misses_in_a_row integer NOT NULL,
    reporters       text NOT NULL,
    times_repaired  integer NOT NULL,
    first_seen      timestamptz NOT NULL,
    last_seen       timestamptz NOT NULL,
    changed_at      timestamptz NOT NULL,
    version         bigint NOT NULL
);
CREATE INDEX IF NOT EXISTS spots_position_idx ON spots USING gist (position);

-- Drives that were already counted, because Kafka may deliver a message twice.
CREATE TABLE IF NOT EXISTS handled_drives (
    id         uuid PRIMARY KEY,
    handled_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS handled_drives_time_idx ON handled_drives (handled_at);
