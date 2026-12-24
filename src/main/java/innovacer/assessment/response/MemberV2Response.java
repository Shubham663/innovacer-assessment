package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record MemberV2Response(
        @JsonProperty("member_id") String memberId,
        @JsonProperty("record_updated_at") String recordUpdatedAt,
        Demographics demographics,
        Assignment assignment,
        Risk risk,
        @JsonProperty("care_gaps") List<String> careGaps,
        @JsonProperty("last_contact") LastContact lastContact,
        Preferences preferences,
        Coverage coverage) {

    public MemberData toMemberData() {
        return new MemberData(
                memberId,
                "",
                "",
                demographics == null ? null : demographics.sex(),
                demographics == null ? null : demographics.birthYear(),
                demographics == null ? null : demographics.language(),
                demographics == null ? null : demographics.phone(),
                assignment == null ? null : assignment.careManager(),
                risk == null ? null : risk.score(),
                careGaps,
                lastContact == null ? null : lastContact.at(),
                lastContact == null ? null : lastContact.outcome(),
                preferences == null || preferences.outreach() == null
                        ? null
                        : preferences.outreach().consent(),
                coverage == null ? null : coverage.status());
    }

    public record Demographics(
            String sex,
            @JsonProperty("birth_year") Integer birthYear,
            String language,
            String phone) {
    }

    public record Assignment(@JsonProperty("care_manager") String careManager) {
    }

    public record Risk(Double score) {
    }

    public record LastContact(String at, String outcome) {
    }

    public record Preferences(Outreach outreach) {
    }

    public record Outreach(String consent) {
    }

    public record Coverage(String status) {
    }
}
