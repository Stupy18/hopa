package ro.hopa.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/** Every error leaves the gateway as application/problem+json with a readable "detail". */
@RestControllerAdvice
public class ErrorHandler {
    private static final Logger log = LoggerFactory.getLogger(ErrorHandler.class);

    private final ObjectMapper json;

    public ErrorHandler(ObjectMapper json) {
        this.json = json;
    }

    @ExceptionHandler
    ProblemDetail onStatus(ResponseStatusException e) {
        return ProblemDetail.forStatusAndDetail(e.getStatusCode(), String.valueOf(e.getReason()));
    }

    /** An internal service said no (for example "streets are still loading"): pass its reason on. */
    @ExceptionHandler
    ProblemDetail onInternalRefusal(HttpClientErrorException e) {
        String detail = "The request was refused";
        try {
            JsonNode body = json.readTree(e.getResponseBodyAsByteArray());
            detail = body.path("detail").asText(detail);
        } catch (IOException notJson) {
            log.warn("Unreadable error from an internal service: {}", e.getMessage());
        }
        return ProblemDetail.forStatusAndDetail(e.getStatusCode(), detail);
    }

    @ExceptionHandler
    ProblemDetail onInternalFailure(RestClientException e) {
        log.error("An internal service failed", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "An internal service is not available");
    }
}
