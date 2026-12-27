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

    /** Returns false for an old event (fewer reports than we already know), which is ignored. */
    public boolean save(PotholeEvent p) {
        return db.sql("""
                        INSERT INTO road_potholes AS r (id, position, severity, reports, first_seen, last_seen)
                        VALUES (:id, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326), :severity, :reports, :firstSeen, :lastSeen)
                        ON CONFLICT (id) DO UPDATE
                        SET position = excluded.position, severity = excluded.severity, reports = excluded.reports,
                            first_seen = excluded.first_seen, last_seen = excluded.last_seen
                        WHERE excluded.reports >= r.reports
                        """)
                .param("id", p.id())
                .param("lon", p.lon())
                .param("lat", p.lat())
                .param("severity", p.severity())
                .param("reports", p.reports())
                .param("firstSeen", Timestamp.from(p.firstSeen()))
                .param("lastSeen", Timestamp.from(p.lastSeen()))
                .update() == 1;
    }

    /** Potholes inside a map window, worst first. */
    public List<PotholeEvent> findIn(double minLon, double minLat, double maxLon, double maxLat, int limit) {
        return db.sql("""
                        SELECT id, ST_Y(position) AS lat, ST_X(position) AS lon, severity, reports, first_seen, last_seen
                        FROM road_potholes
                        WHERE position && ST_MakeEnvelope(:minLon, :minLat, :maxLon, :maxLat, 4326)
                        ORDER BY severity DESC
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
                        rs.getInt("reports"),
                        rs.getTimestamp("first_seen").toInstant(),
                        rs.getTimestamp("last_seen").toInstant()))
                .list();
    }

    public void deleteAll() {
        db.sql("TRUNCATE road_potholes").update();
    }
}
