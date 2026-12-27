package ro.hopa.report;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ro.hopa.contracts.ReportJob;

/** The gateway declares report.jobs with the same settings, so either service may start first. */
@Configuration
public class ReportQueues {

    /** After the last failed attempt, RabbitMQ moves the job to report.failed. */
    @Bean
    Queue reportJobs() {
        return QueueBuilder.durable(ReportJob.QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(ReportJob.FAILED_QUEUE)
                .build();
    }

    @Bean
    Queue failedReportJobs() {
        return QueueBuilder.durable(ReportJob.FAILED_QUEUE).build();
    }
}
