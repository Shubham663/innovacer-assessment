package innovacer.assessment;

public record IngestionRecord<T>(
        T data,
        String sourceResource,
        Integer recordIndex,
        String payload) {
}
