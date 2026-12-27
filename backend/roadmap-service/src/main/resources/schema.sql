CREATE TABLE IF NOT EXISTS road_potholes (
    id         uuid PRIMARY KEY,
    position   geometry(Point, 4326) NOT NULL,
    severity   double precision NOT NULL,
    reports    integer NOT NULL,
    first_seen timestamptz NOT NULL,
    last_seen  timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS road_potholes_position_idx ON road_potholes USING gist (position);
