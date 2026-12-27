package ro.hopa.gateway;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP clients for the services behind the gateway. */
@Component
public class InternalServices {
    private final RestClient detection;
    private final RestClient roadmap;
    private final RestClient simulator;
    private final RestClient reports;

    public InternalServices(GatewayProperties properties, RestClient.Builder builder) {
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(2));
        http.setReadTimeout(Duration.ofSeconds(10));
        this.detection = builder.clone().requestFactory(http).baseUrl(properties.detectionUrl()).build();
        this.roadmap = builder.clone().requestFactory(http).baseUrl(properties.roadmapUrl()).build();
        this.simulator = builder.clone().requestFactory(http).baseUrl(properties.simulatorUrl()).build();
        this.reports = builder.clone().requestFactory(http).baseUrl(properties.reportUrl()).build();
    }

    public RestClient detection() {
        return detection;
    }

    public RestClient roadmap() {
        return roadmap;
    }

    public RestClient simulator() {
        return simulator;
    }

    public RestClient reports() {
        return reports;
    }
}
