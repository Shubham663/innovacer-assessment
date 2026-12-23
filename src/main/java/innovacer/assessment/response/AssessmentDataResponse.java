package innovacer.assessment.response;

import java.util.List;

public record AssessmentDataResponse(
        List<MemberRecord> members,
        List<ClaimRecord> claims) {
}
