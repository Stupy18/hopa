-- Table of the first detector.
DROP TABLE IF EXISTS road_potholes;

CREATE TABLE IF NOT EXISTS road_spots (
    id             uuid PRIMARY KEY,
    position       geometry(Point, 4326) NOT NULL,
    severity       double precision NOT NULL,
    status         text NOT NULL CHECK (status IN ('ACTIVE', 'REPAIRED')),
    reports        integer NOT NULL,
    passes         integer NOT NULL,
    times_repaired integer NOT NULL,
    first_seen     timestamptz NOT NULL,
    last_seen      timestamptz NOT NULL,
    changed_at     timestamptz NOT NULL,
    version        bigint NOT NULL
);
CREATE INDEX IF NOT EXISTS road_spots_position_idx ON road_spots USING gist (position);
