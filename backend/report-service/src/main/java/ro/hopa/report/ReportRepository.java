package ro.hopa.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ro.hopa.contracts.ReportJob;

@Repository
public class ReportRepository {
    private final JdbcClient db;

    public ReportRepository(JdbcClient db) {
        this.db = db;
    }

    public record Report(UUID id, String status, Instant requestedAt) {
    }

    /** Returns false when the report is already done, so a repeated job does no work. */
    public boolean begin(ReportJob job) {
        return db.sql("""
                        INSERT INTO reports AS r (id, requested_by, status, requested_at)
                        VALUES (:id, :requestedBy, 'WORKING', :requestedAt)
                        ON CONFLICT (id) DO UPDATE SET status = 'WORKING' WHERE r.status <> 'DONE'
                        """)
                .param("id", job.id())
                .param("requestedBy", job.requestedBy())
                .param("requestedAt", Timestamp.from(job.requestedAt()))
                .update() == 1;
    }

    public void finish(UUID id, byte[] pdf) {
        db.sql("UPDATE reports SET status = 'DONE', pdf = :pdf WHERE id = :id")
                .param("pdf", pdf)
                .param("id", id)
                .update();
    }

    public void fail(ReportJob job) {
        db.sql("""
                        INSERT INTO reports AS r (id, requested_by, status, requested_at)
                        VALUES (:id, :requestedBy, 'FAILED', :requestedAt)
                        ON CONFLICT (id) DO UPDATE SET status = 'FAILED' WHERE r.status <> 'DONE'
                        """)
                .param("id", job.id())
                .param("requestedBy", job.requestedBy())
                .param("requestedAt", Timestamp.from(job.requestedAt()))
                .update();
    }

    public List<Report> latest(String user) {
        return db.sql("""
                        SELECT id, status, requested_at FROM reports
                        WHERE requested_by = :user
                        ORDER BY requested_at DESC
                        LIMIT 5
                        """)
                .param("user", user)
                .query((rs, row) -> new Report(
                        rs.getObject("id", UUID.class),
                        rs.getString("status"),
                        rs.getTimestamp("requested_at").toInstant()))
                .list();
    }

    /** Only the user who asked for a report can read it. */
    public Optional<byte[]> pdf(UUID id, String user) {
        return db.sql("SELECT pdf FROM reports WHERE id = :id AND requested_by = :user AND status = 'DONE'")
                .param("id", id)
                .param("user", user)
                .query((rs, row) -> rs.getBytes("pdf"))
                .optional();
    }
}
