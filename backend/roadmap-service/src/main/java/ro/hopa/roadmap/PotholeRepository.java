package ro.hopa.roadmap;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ro.hopa.contracts.PotholeEvent;

@Repository
public class PotholeRepository {
    private final JdbcClient db;

    public PotholeRepository(JdbcClient db) {
        this.db = db;
    }

    /** Returns false for an event that is older than what we already know; it is ignored. */
    public boolean save(PotholeEvent p) {
        return db.sql("""
                        INSERT INTO road_spots AS r (id, position, severity, status, reports, passes, times_repaired,
                                                     first_seen, last_seen, changed_at, version)
                        VALUES (:id, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326), :severity, :status, :reports, :passes,
                                :timesRepaired, :firstSeen, :lastSeen, :changedAt, :version)
                        ON CONFLICT (id) DO UPDATE
                        SET position = excluded.position, severity = excluded.severity, status = excluded.status,
                            reports = excluded.reports, passes = excluded.passes, times_repaired = excluded.times_repaired,
                            last_seen = excluded.last_seen, changed_at = excluded.changed_at, version = excluded.version
                        WHERE excluded.version >= r.version
                        """)
                .param("id", p.id())
                .param("lon", p.lon())
                .param("lat", p.lat())
                .param("severity", p.severity())
                .param("status", p.status().name())
                .param("reports", p.reports())
                .param("passes", p.passes())
                .param("timesRepaired", p.timesRepaired())
                .param("firstSeen", Timestamp.from(p.firstSeen()))
                .param("lastSeen", Timestamp.from(p.lastSeen()))
                .param("changedAt", Timestamp.from(p.changedAt()))
                .param("version", p.version())
                .update() == 1;
    }

    /** Active and repaired potholes inside a map window, active ones first, worst first. */
    public List<PotholeEvent> findIn(double minLon, double minLat, double maxLon, double maxLat, int limit) {
        return db.sql("""
                        SELECT id, ST_Y(position) AS lat, ST_X(position) AS lon, severity, status, reports, passes,
                               times_repaired, first_seen, last_seen, changed_at, version
                        FROM road_spots
                        WHERE position && ST_MakeEnvelope(:minLon, :minLat, :maxLon, :maxLat, 4326)
                        ORDER BY status, severity DESC
                        LIMIT :limit
                        """)
                .param("minLon", minLon)
                .param("minLat", minLat)
                .param("maxLon", maxLon)
                .param("maxLat", maxLat)
                .param("limit", limit)
                .query((rs, row) -> new PotholeEvent(
                        rs.getObject("id", UUID.class),
                        rs.getDouble("lat"),
                        rs.getDouble("lon"),
                        rs.getDouble("severity"),
                        PotholeEvent.Status.valueOf(rs.getString("status")),
                        rs.getInt("reports"),
                        rs.getInt("passes"),
                        rs.getInt("times_repaired"),
                        rs.getTimestamp("first_seen").toInstant(),
                        rs.getTimestamp("last_seen").toInstant(),
                        rs.getTimestamp("changed_at").toInstant(),
                        rs.getLong("version")))
                .list();
    }

    public void deleteAll() {
        db.sql("TRUNCATE road_spots").update();
    }
}
