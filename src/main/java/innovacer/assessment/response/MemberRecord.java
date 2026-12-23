package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record MemberRecord(
        @JsonProperty("member_id") Long memberId,
        @JsonProperty("member_keys") List<String> memberKeys,
        @JsonProperty("first_name") String firstName,
        @JsonProperty("last_name") String lastName,
        String sex,
        @JsonProperty("birth_year") Integer birthYear,
        @JsonProperty("preferred_language") String preferredLanguage,
        String phone,
        @JsonProperty("care_manager") String careManager,
        @JsonProperty("risk_score") Double riskScore,
        @JsonProperty("open_gaps") List<String> openGaps,
        @JsonProperty("last_contact_at") String lastContactAt,
        @JsonProperty("last_contact_outcome") String lastContactOutcome,
        @JsonProperty("outreach_consent") String outreachConsent,
        @JsonProperty("enrollment_status") String enrollmentStatus) {
}
