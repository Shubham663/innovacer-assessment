package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DataImportResult(
        @JsonProperty("members_processed") int membersProcessed,
        @JsonProperty("claims_processed") int claimsProcessed,
        @JsonProperty("failures_recorded") int failuresRecorded,
        @JsonProperty("ingestion_run_id") String ingestionRunId) {
}
