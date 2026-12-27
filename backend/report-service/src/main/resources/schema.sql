CREATE TABLE IF NOT EXISTS reports (
    id           uuid PRIMARY KEY,
    requested_by text NOT NULL,
    status       text NOT NULL CHECK (status IN ('WORKING', 'DONE', 'FAILED')),
    requested_at timestamptz NOT NULL,
    pdf          bytea
);
CREATE INDEX IF NOT EXISTS reports_user_idx ON reports (requested_by, requested_at DESC);
