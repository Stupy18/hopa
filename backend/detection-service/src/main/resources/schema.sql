CREATE TABLE IF NOT EXISTS potholes (
    id         uuid PRIMARY KEY,
    position   geography(Point, 4326) NOT NULL,
    severity   double precision NOT NULL,
    reports    integer NOT NULL,
    first_seen timestamptz NOT NULL,
    last_seen  timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS potholes_position_idx ON potholes USING gist (position);

CREATE TABLE IF NOT EXISTS bumps (
    id          uuid PRIMARY KEY,
    reporter    text NOT NULL,
    position    geography(Point, 4326) NOT NULL,
    severity    double precision NOT NULL,
    occurred_at timestamptz NOT NULL,
    pothole_id  uuid REFERENCES potholes (id)
);
CREATE INDEX IF NOT EXISTS bumps_position_idx ON bumps USING gist (position);
CREATE INDEX IF NOT EXISTS bumps_pothole_idx ON bumps (pothole_id);
