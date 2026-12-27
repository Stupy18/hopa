package ro.hopa.detection;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.DriveEvent.Point;

@Repository
public class SpotRepository {
    /** Wide enough for every spot that a bump beside the path could belong to. */
    private static final double SEARCH_METERS = 40;

    private final JdbcClient db;

    public SpotRepository(JdbcClient db) {
        this.db = db;
    }

    /** Holds the names until the end of the transaction. Always sorted, so two drives cannot block each other. */
    void lock(Collection<String> sortedNames) {
        for (String name : sortedNames) {
            db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:name, 0))")
                    .param("name", name)
                    .query((rs, row) -> 1)
                    .single();
        }
    }

    /** Spots around the path, locked in the order of their id. */
    List<Spot> findNear(DriveEvent drive) {
        return db.sql("""
                        SELECT id, ST_Y(position::geometry) AS lat, ST_X(position::geometry) AS lon, severity, status,
                               hits, passes, misses_in_a_row, reporters, times_repaired,
                               first_seen, last_seen, changed_at, version
                        FROM spots
                        WHERE ST_DWithin(position, ST_GeogFromText(:path), :radius)
                        ORDER BY id
                        FOR UPDATE
                        """)
                .param("path", wkt(drive.points()))
                .param("radius", SEARCH_METERS)
                .query(SpotRepository::toSpot)
                .list();
    }

    /** Returns false when this drive has been handled before. */
    boolean markHandled(UUID driveId) {
        return db.sql("INSERT INTO handled_drives (id) VALUES (:id) ON CONFLICT DO NOTHING")
                .param("id", driveId)
                .update() == 1;
    }

    void forgetOldDrives() {
        db.sql("DELETE FROM handled_drives WHERE handled_at < now() - interval '1 day'").update();
    }

    void save(Spot s) {
        db.sql("""
                        INSERT INTO spots (id, position, severity, status, hits, passes, misses_in_a_row, reporters,
                                           times_repaired, first_seen, last_seen, changed_at, version)
                        VALUES (:id, ST_MakePoint(:lon, :lat)::geography, :severity, :status, :hits, :passes, :misses,
                                :reporters, :timesRepaired, :firstSeen, :lastSeen, :changedAt, :version)
                        ON CONFLICT (id) DO UPDATE
                        SET position = excluded.position, severity = excluded.severity, status = excluded.status,
                            hits = excluded.hits, passes = excluded.passes, misses_in_a_row = excluded.misses_in_a_row,
                            reporters = excluded.reporters, times_repaired = excluded.times_repaired,
                            last_seen = excluded.last_seen, changed_at = excluded.changed_at, version = excluded.version
                        """)
                .param("id", s.id())
                .param("lon", s.lon())
                .param("lat", s.lat())
                .param("severity", s.severity())
                .param("status", s.status().name())
                .param("hits", s.hits())
                .param("passes", s.passes())
                .param("misses", s.missesInARow())
                .param("reporters", String.join("\n", s.reporters()))
                .param("timesRepaired", s.timesRepaired())
                .param("firstSeen", Timestamp.from(s.firstSeen()))
                .param("lastSeen", Timestamp.from(s.lastSeen()))
                .param("changedAt", Timestamp.from(s.changedAt()))
                .param("version", s.version())
                .update();
    }

    void delete(UUID id) {
        db.sql("DELETE FROM spots WHERE id = :id").param("id", id).update();
    }

    void deleteAll() {
        db.sql("TRUNCATE spots, handled_drives").update();
    }

    private static String wkt(List<Point> points) {
        String list = points.stream().map(p -> p.lon() + " " + p.lat()).collect(Collectors.joining(","));
        return points.size() == 1 ? "POINT(" + list + ")" : "LINESTRING(" + list + ")";
    }

    private static Spot toSpot(ResultSet rs, int row) throws SQLException {
        String reporters = rs.getString("reporters");
        return new Spot(
                rs.getObject("id", UUID.class),
                rs.getDouble("lat"),
                rs.getDouble("lon"),
                rs.getDouble("severity"),
                Spot.Status.valueOf(rs.getString("status")),
                rs.getInt("hits"),
                rs.getInt("passes"),
                rs.getInt("misses_in_a_row"),
                reporters.isEmpty() ? List.of() : List.of(reporters.split("\n")),
                rs.getInt("times_repaired"),
                rs.getTimestamp("first_seen").toInstant(),
                rs.getTimestamp("last_seen").toInstant(),
                rs.getTimestamp("changed_at").toInstant(),
                rs.getLong("version"));
    }
}
