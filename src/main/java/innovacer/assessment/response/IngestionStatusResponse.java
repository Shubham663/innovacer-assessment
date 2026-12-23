package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

public record IngestionStatusResponse(
        @JsonProperty("completed_runs") long completedRuns,
        @JsonProperty("members_processed_total") long membersProcessedTotal,
        @JsonProperty("claims_processed_total") long claimsProcessedTotal,
        @JsonProperty("failures_recorded_total") long failuresRecordedTotal,
        @JsonProperty("last_run_id") String lastRunId,
        @JsonProperty("last_run_at") Instant lastRunAt,
        @JsonProperty("last_run_status") String lastRunStatus,
        @JsonProperty("last_run_members_processed") Integer lastRunMembersProcessed,
        @JsonProperty("last_run_claims_processed") Integer lastRunClaimsProcessed,
        @JsonProperty("last_run_failures_recorded") Integer lastRunFailuresRecorded) {
}
