package ro.hopa.report;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Only reachable inside the Docker network. The gateway fills in the logged-in user. */
@RestController
public class ReportController {
    private final ReportRepository reports;

    public ReportController(ReportRepository reports) {
        this.reports = reports;
    }

    @GetMapping("/internal/reports")
    public List<ReportRepository.Report> latest(@RequestParam("user") String user) {
        return reports.latest(user);
    }

    @GetMapping(path = "/internal/reports/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public byte[] pdf(@PathVariable("id") UUID id, @RequestParam("user") String user) {
        return reports.pdf(id, user)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No finished report with this id"));
    }
}
