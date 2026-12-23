package innovacer.assessment;

import innovacer.assessment.response.AssessmentDataResponse;
import innovacer.assessment.response.DataImportResult;
import innovacer.assessment.response.IngestionFailureRecord;
import innovacer.assessment.response.IngestionStatusResponse;
import innovacer.assessment.response.MemberRecord;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
public class AssessmentDataController {

    private final AssessmentDataRepository assessmentDataRepository;
    private final ResourceDataService resourceDataService;

    public AssessmentDataController(
            AssessmentDataRepository assessmentDataRepository,
            ResourceDataService resourceDataService) {
        this.assessmentDataRepository = assessmentDataRepository;
        this.resourceDataService = resourceDataService;
    }

    @GetMapping("/api/data")
    public AssessmentDataResponse getAllData() {
        return assessmentDataRepository.getAllData();
    }

    @PostMapping("/api/data/ingest")
    public DataImportResult reimportRecords() {
        return resourceDataService.reimportRecordsFromResources();
    }

    @GetMapping("/api/admin/status")
    public IngestionStatusResponse getIngestionStatus() {
        return resourceDataService.getIngestionStatus();
    }

    @GetMapping("/api/admin/failures")
    public List<IngestionFailureRecord> getIngestionFailures() {
        return assessmentDataRepository.getIngestionFailures();
    }

    @GetMapping("/api/members/{memberKey}")
    public MemberRecord getMemberByKey(@PathVariable String memberKey) {
        if (memberKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "memberKey must not be blank");
        }
        return assessmentDataRepository.getMemberByKey(memberKey.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Member key was not found"));
    }

    @GetMapping("/api/members")
    public List<MemberRecord> getMembersByCareManager(
            @RequestParam("care_manager") String careManager,
            @RequestParam(value = "name", required = false) String name) {
        if (careManager.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "care_manager must not be blank");
        }
        if (name != null && name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must not be blank");
        }
        // Future manager-scoped updates should refresh rankings only for this care manager's records.
        String exactName = name == null ? null : name.trim();
        return assessmentDataRepository.getMembersByCareManager(careManager.trim(), exactName);
    }
}
