package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ClaimData(
        @JsonProperty("member_key") String memberKey,
        String code,
        @JsonProperty("service_date") String serviceDate,
        @JsonProperty("received_date") String receivedDate,
        String note) {
}
