package innovacer.assessment.response;

import java.util.List;

public record AssessmentDataResponse(
        List<MembersResponse> members,
        List<ClaimData> claims) {
}
