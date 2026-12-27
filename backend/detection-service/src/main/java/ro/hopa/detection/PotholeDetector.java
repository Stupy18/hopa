package ro.hopa.detection;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.hopa.contracts.BumpEvent;
import ro.hopa.contracts.GeoCell;
import ro.hopa.contracts.PotholeEvent;

/**
 * Detector v1: a spot becomes a pothole when enough different cars hit it.
 * Later bumps near a known pothole make its position and severity more precise.
 */
@Service
public class PotholeDetector {
    private final JdbcClient db;
    private final double radiusMeters;
    private final int minReporters;
    private final double minSeverity;

    public PotholeDetector(JdbcClient db,
                           @Value("${hopa.detection.radius-meters}") double radiusMeters,
                           @Value("${hopa.detection.min-reporters}") int minReporters,
                           @Value("${hopa.detection.min-severity}") double minSeverity) {
        this.db = db;
        this.radiusMeters = radiusMeters;
        this.minReporters = minReporters;
        this.minSeverity = minSeverity;
    }

    /** Returns the pothole this bump created or changed, or empty if it is not a pothole (yet). */
    @Transactional
    public Optional<PotholeEvent> handle(BumpEvent bump) {
        if (bump.severity() < minSeverity) {
            return Optional.empty();
        }
        // Two threads must not both create a pothole for the same spot.
        for (String cell : GeoCell.around(bump.lat(), bump.lon(), radiusMeters)) {
            db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:cell, 0))")
                    .param("cell", cell)
                    .query((rs, row) -> 1)
                    .single();
        }

        int inserted = db.sql("""
                        INSERT INTO bumps (id, reporter, position, severity, occurred_at)
                        VALUES (:id, :reporter, ST_MakePoint(:lon, :lat)::geography, :severity, :occurredAt)
                        ON CONFLICT (id) DO NOTHING
                        """)
                .param("id", bump.id())
                .param("reporter", bump.reporter())
                .param("lon", bump.lon())
                .param("lat", bump.lat())
                .param("severity", bump.severity())
                .param("occurredAt", Timestamp.from(bump.occurredAt()))
                .update();
        if (inserted == 0) {
            return potholeOfBump(bump.id());
        }

        Optional<UUID> known = nearestPothole(bump);
        if (known.isPresent()) {
            db.sql("UPDATE bumps SET pothole_id = :pothole WHERE id = :id")
                    .param("pothole", known.get())
                    .param("id", bump.id())
                    .update();
            return Optional.of(recalculate(known.get()));
        }

        int reporters = db.sql("""
                        SELECT count(DISTINCT reporter) FROM bumps
                        WHERE pothole_id IS NULL
                          AND ST_DWithin(position, ST_MakePoint(:lon, :lat)::geography, :radius)
                        """)
                .param("lon", bump.lon())
                .param("lat", bump.lat())
                .param("radius", radiusMeters)
                .query(Integer.class)
                .single();
        if (reporters < minReporters) {
            return Optional.empty();
        }

        UUID id = UUID.randomUUID();
        db.sql("""
                        INSERT INTO potholes (id, position, severity, reports, first_seen, last_seen)
                        VALUES (:id, ST_MakePoint(:lon, :lat)::geography, :severity, 1, now(), now())
                        """)
                .param("id", id)
                .param("lon", bump.lon())
                .param("lat", bump.lat())
                .param("severity", bump.severity())
                .update();
        db.sql("""
                        UPDATE bumps SET pothole_id = :id
                        WHERE pothole_id IS NULL
                          AND ST_DWithin(position, ST_MakePoint(:lon, :lat)::geography, :radius)
                        """)
                .param("id", id)
                .param("lon", bump.lon())
                .param("lat", bump.lat())
                .param("radius", radiusMeters)
                .update();
        return Optional.of(recalculate(id));
    }

    @Transactional
    public void deleteAll() {
        db.sql("TRUNCATE bumps, potholes").update();
    }

    private Optional<UUID> nearestPothole(BumpEvent bump) {
        return db.sql("""
                        SELECT id FROM potholes
                        WHERE ST_DWithin(position, ST_MakePoint(:lon, :lat)::geography, :radius)
                        ORDER BY ST_Distance(position, ST_MakePoint(:lon, :lat)::geography)
                        LIMIT 1
                        """)
                .param("lon", bump.lon())
                .param("lat", bump.lat())
                .param("radius", radiusMeters)
                .query(UUID.class)
                .optional();
    }

    /** Position and severity are averages over all bumps of the pothole. */
    private PotholeEvent recalculate(UUID id) {
        return db.sql("""
                        UPDATE potholes p
                        SET position = s.position, severity = s.severity, reports = s.reports,
                            first_seen = s.first_seen, last_seen = s.last_seen
                        FROM (SELECT ST_Centroid(ST_Collect(position::geometry))::geography AS position,
                                     avg(severity) AS severity, count(*) AS reports,
                                     min(occurred_at) AS first_seen, max(occurred_at) AS last_seen
                              FROM bumps WHERE pothole_id = :id) s
                        WHERE p.id = :id
                        RETURNING p.id, ST_Y(p.position::geometry) AS lat, ST_X(p.position::geometry) AS lon,
                                  p.severity, p.reports, p.first_seen, p.last_seen
                        """)
                .param("id", id)
                .query(PotholeDetector::toEvent)
                .single();
    }

    private Optional<PotholeEvent> potholeOfBump(UUID bumpId) {
        return db.sql("""
                        SELECT p.id, ST_Y(p.position::geometry) AS lat, ST_X(p.position::geometry) AS lon,
                               p.severity, p.reports, p.first_seen, p.last_seen
                        FROM potholes p JOIN bumps b ON b.pothole_id = p.id
                        WHERE b.id = :id
                        """)
                .param("id", bumpId)
                .query(PotholeDetector::toEvent)
                .optional();
    }

    private static PotholeEvent toEvent(ResultSet rs, int row) throws SQLException {
        return new PotholeEvent(
                rs.getObject("id", UUID.class),
                rs.getDouble("lat"),
                rs.getDouble("lon"),
                rs.getDouble("severity"),
                rs.getInt("reports"),
                rs.getTimestamp("first_seen").toInstant(),
                rs.getTimestamp("last_seen").toInstant());
    }
}
