package innovacer.assessment;

import innovacer.assessment.response.AssessmentDataResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssessmentDataController {

    private final ResourceDataService resourceDataService;

    public AssessmentDataController(ResourceDataService resourceDataService) {
        this.resourceDataService = resourceDataService;
    }

    @GetMapping("/api/data")
    public AssessmentDataResponse getAllData() {
        return resourceDataService.getAllData();
    }
}
