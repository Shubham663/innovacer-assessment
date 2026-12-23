package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DataImportResult(
        @JsonProperty("members_processed") int membersProcessed,
        @JsonProperty("claims_processed") int claimsProcessed) {
}
