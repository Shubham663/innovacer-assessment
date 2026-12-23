package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

public record IngestionFailureRecord(
        @JsonProperty("failure_id") long failureId,
        @JsonProperty("ingestion_run_id") String ingestionRunId,
        @JsonProperty("record_type") String recordType,
        @JsonProperty("source_resource") String sourceResource,
        @JsonProperty("record_index") Integer recordIndex,
        String payload,
        @JsonProperty("failure_reason") String failureReason,
        @JsonProperty("failed_at") Instant failedAt) {
}
