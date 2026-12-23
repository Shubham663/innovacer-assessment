package innovacer.assessment;

public record IngestionSaveResult(
        int membersProcessed,
        int claimsProcessed,
        int failuresRecorded) {
}
