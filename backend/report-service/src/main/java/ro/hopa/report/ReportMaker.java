package ro.hopa.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import ro.hopa.contracts.ReportJob;

/** Collects the data for a report and lets the function turn it into a PDF. */
@Component
public class ReportMaker {
    private static final Logger log = LoggerFactory.getLogger(ReportMaker.class);
    private static final String BBOX = "?minLon={a}&minLat={b}&maxLon={c}&maxLat={d}";

    private final RestClient http;
    private final ObjectMapper json;
    private final String roadmapUrl;
    private final String streetsUrl;
    private final String functionUrl;

    public ReportMaker(@Value("${hopa.roadmap-url}") String roadmapUrl,
                       @Value("${hopa.streets-url}") String streetsUrl,
                       @Value("${hopa.function-url}") String functionUrl,
                       RestClient.Builder builder,
                       ObjectMapper json) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.http = builder.clone().requestFactory(factory).build();
        this.json = json;
        this.roadmapUrl = roadmapUrl;
        this.streetsUrl = streetsUrl;
        this.functionUrl = functionUrl;
    }

    byte[] makePdf(ReportJob job) throws JsonProcessingException {
        ObjectNode input = json.createObjectNode();
        input.set("job", json.valueToTree(job));
        input.set("potholes", get(roadmapUrl + "/internal/potholes" + BBOX, job));
        input.set("streets", streets(job));
        return invokeFunction(input);
    }

    /** The report is still useful without the street lines and names. */
    private JsonNode streets(ReportJob job) {
        try {
            return get(streetsUrl + "/internal/streets" + BBOX, job);
        } catch (RestClientException e) {
            log.warn("No streets for report {}: {}", job.id(), e.getMessage());
            return json.createArrayNode();
        }
    }

    private JsonNode get(String url, ReportJob job) {
        return http.get().uri(url, job.minLon(), job.minLat(), job.maxLon(), job.maxLat())
                .retrieve()
                .body(JsonNode.class);
    }

    /** AWS Lambda "Invoke" call. A failed function also answers 200, but with an errorMessage. */
    private byte[] invokeFunction(ObjectNode input) throws JsonProcessingException {
        byte[] answer = http.post().uri(functionUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.writeValueAsString(input))
                .retrieve()
                .body(byte[].class);
        JsonNode output;
        try {
            output = json.readTree(answer);
        } catch (IOException e) {
            throw new IllegalStateException("The PDF function did not answer with JSON", e);
        }
        if (!output.path("pdfBase64").isTextual()) {
            throw new IllegalStateException("The PDF function failed: " + output.path("errorMessage").asText("no PDF"));
        }
        return Base64.getDecoder().decode(output.path("pdfBase64").asText());
    }
}
