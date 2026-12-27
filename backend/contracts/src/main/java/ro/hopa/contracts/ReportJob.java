package ro.hopa.contracts;

import java.time.Instant;
import java.util.UUID;

/** RabbitMQ: "make a PDF report about this part of the map". Exactly one worker does each job. */
public record ReportJob(
        UUID id,
        String requestedBy,
        double minLon,
        double minLat,
        double maxLon,
        double maxLat,
        Instant requestedAt) {

    /** Jobs waiting for a worker. */
    public static final String QUEUE = "report.jobs";
    /** Jobs that failed every attempt. */
    public static final String FAILED_QUEUE = "report.failed";
}
