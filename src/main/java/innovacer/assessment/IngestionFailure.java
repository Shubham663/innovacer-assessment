package innovacer.assessment;

public record IngestionFailure(
        String recordType,
        String sourceResource,
        Integer recordIndex,
        String payload,
        String failureReason) {
}
