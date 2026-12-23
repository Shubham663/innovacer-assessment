package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ClaimRecord(
        @JsonProperty("claim_id") Long claimId,
        @JsonProperty("member_key") String memberKey,
        @JsonProperty("member_id") Long memberId,
        String code,
        @JsonProperty("service_date") String serviceDate,
        @JsonProperty("received_date") String receivedDate,
        String note) {
}
