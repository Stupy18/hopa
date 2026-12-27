package ro.hopa.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import ro.hopa.contracts.ReportJob;
import ro.hopa.contracts.Topics;

/**
 * Takes one job at a time. A job is removed from the queue only when this method returns, so a crash
 * loses nothing. An exception means: try again (see application.yml), then move to report.failed.
 */
@Component
public class ReportWorker {
    private static final Logger log = LoggerFactory.getLogger(ReportWorker.class);

    private final ReportRepository reports;
    private final ReportMaker maker;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public ReportWorker(ReportRepository reports, ReportMaker maker, StringRedisTemplate redis, ObjectMapper json) {
        this.reports = reports;
        this.maker = maker;
        this.redis = redis;
        this.json = json;
    }

    @RabbitListener(queues = ReportJob.QUEUE)
    public void onJob(String message) throws JsonProcessingException {
        ReportJob job = json.readValue(message, ReportJob.class);
        if (!reports.begin(job)) {
            log.info("Report {} is already done; the job was delivered twice", job.id());
            return;
        }
        reports.finish(job.id(), maker.makePdf(job));
        announce(job, "DONE");
        log.info("Report {} is ready", job.id());
    }

    @RabbitListener(queues = ReportJob.FAILED_QUEUE)
    public void onFailedJob(String message) {
        try {
            ReportJob job = json.readValue(message, ReportJob.class);
            log.error("Giving up on report {}", job.id());
            reports.fail(job);
            announce(job, "FAILED");
        } catch (JsonProcessingException e) {
            log.error("Dropping a report job that is not valid JSON: {}", e.getOriginalMessage());
        }
    }

    /** Goes to every open map, but contains only the id. The PDF itself needs a login. */
    private void announce(ReportJob job, String status) throws JsonProcessingException {
        redis.convertAndSend(Topics.LIVE_CHANNEL, json.writeValueAsString(
                Map.of("type", "report", "data", Map.of("id", job.id(), "status", status))));
    }
}
