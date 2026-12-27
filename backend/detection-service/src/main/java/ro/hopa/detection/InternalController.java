package ro.hopa.detection;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only reachable inside the Docker network. */
@RestController
public class InternalController {
    private final PotholeDetector detector;

    public InternalController(PotholeDetector detector) {
        this.detector = detector;
    }

    @DeleteMapping("/internal/data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAll() {
        detector.deleteAll();
    }
}
