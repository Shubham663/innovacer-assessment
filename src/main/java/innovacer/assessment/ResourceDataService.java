package innovacer.assessment;

import innovacer.assessment.response.ClaimData;
import innovacer.assessment.response.DataImportResult;
import innovacer.assessment.response.IngestionStatusResponse;
import innovacer.assessment.response.MemberData;
import innovacer.assessment.response.MemberV2Response;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
public class ResourceDataService implements CommandLineRunner {

    private static final String MEMBERS_RESOURCE_PATTERN = "classpath*:members_page_*.json";
    private static final String MEMBERS_V2_RESOURCE = "classpath:members_v2.json";
    private static final String CLAIMS_RESOURCE = "classpath:recent_claims.json";
    private static final Set<String> MEMBER_FIELDS = Set.of(
            "member_key", "first_name", "last_name", "sex", "birth_year",
            "preferred_language", "phone", "care_manager", "risk_score", "open_gaps",
            "last_contact_at", "last_contact_outcome", "outreach_consent", "enrollment_status");
    private static final Set<String> CLAIM_FIELDS = Set.of(
            "member_key", "code", "service_date", "received_date", "note");
    private static final Set<String> MEMBER_V2_FIELDS = Set.of(
            "member_id", "record_updated_at", "demographics", "assignment", "risk",
            "care_gaps", "last_contact", "preferences", "coverage");

    private final ResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();
    private final ObjectMapper objectMapper;
    private final AssessmentDataRepository assessmentDataRepository;
    private volatile IngestionStatusResponse ingestionStatus =
            new IngestionStatusResponse(0, 0, 0, 0, null, null, "not_run", null, null, null);

    public ResourceDataService(
            ObjectMapper objectMapper,
            AssessmentDataRepository assessmentDataRepository) {
        this.objectMapper = objectMapper;
        this.assessmentDataRepository = assessmentDataRepository;
    }

    @Override
    public void run(String... args) {
        DataImportResult result = performImport();
        System.out.printf(
                "Processed %d members and %d claims; recorded %d failures.%n",
                result.membersProcessed(),
                result.claimsProcessed(),
                result.failuresRecorded());
    }

    public DataImportResult reimportRecordsFromResources() {
        return performImport();
    }

    public IngestionStatusResponse getIngestionStatus() {
        return ingestionStatus;
    }

    private synchronized DataImportResult performImport() {
        String runId = UUID.randomUUID().toString();
        beginRun(runId);
        ParsedImport parsed = ParsedImport.empty();
        try {
            parsed = loadRecords();
            IngestionSaveResult saved = assessmentDataRepository.saveAll(
                    parsed.members(),
                    parsed.claims(),
                    parsed.failures(),
                    runId);
            DataImportResult result = new DataImportResult(
                    saved.membersProcessed(),
                    saved.claimsProcessed(),
                    saved.failuresRecorded(),
                    runId);
            recordCompletedRun(result);
            return result;
        } catch (RuntimeException exception) {
            List<IngestionFailure> failures = new ArrayList<>(parsed.failures());
            String reason = "Import transaction failed: " + errorMessage(exception);
            parsed.members().forEach(record -> failures.add(failure(
                    "member", record.sourceResource(), record.recordIndex(), record.payload(), reason)));
            parsed.claims().forEach(record -> failures.add(failure(
                    "claim", record.sourceResource(), record.recordIndex(), record.payload(), reason)));

            int failuresRecorded = 0;
            try {
                assessmentDataRepository.saveFailures(runId, failures);
                failuresRecorded = failures.size();
            } catch (RuntimeException failureWriteException) {
                exception.addSuppressed(failureWriteException);
            }
            recordFailedRun(runId, failuresRecorded);
            throw exception;
        }
    }

    private ParsedImport loadRecords() {
        List<IngestionRecord<MemberData>> members = new ArrayList<>();
        List<IngestionRecord<ClaimData>> claims = new ArrayList<>();
        List<IngestionFailure> failures = new ArrayList<>();
        loadMembers(members, failures);
        loadClaims(claims, failures);
        return new ParsedImport(List.copyOf(members), List.copyOf(claims), List.copyOf(failures));
    }

    private void loadMembers(
            List<IngestionRecord<MemberData>> members,
            List<IngestionFailure> failures) {
        Resource[] resources;
        try {
            resources = resourceResolver.getResources(MEMBERS_RESOURCE_PATTERN);
        } catch (IOException exception) {
            failures.add(failure(
                    "member", MEMBERS_RESOURCE_PATTERN, null, "", errorMessage(exception)));
            return;
        }
        Arrays.sort(resources, Comparator.comparing(Resource::getFilename));
        if (resources.length == 0) {
            failures.add(failure(
                    "member", MEMBERS_RESOURCE_PATTERN, null, "", "No member page resources found"));
        }

        for (Resource resource : resources) {
            String source = resource.getFilename();
            String payload = readPayload(resource, "member", source, failures);
            if (payload == null) {
                continue;
            }
            JsonNode root = parseRoot(payload, "member", source, failures);
            if (root == null) {
                continue;
            }
            JsonNode data = !root.isObject() ? null : root.get("data");
            if (data == null || !data.isArray()) {
                failures.add(failure(
                        "member", source, null, payload, "Expected a JSON object with an array field named 'data'"));
                continue;
            }

            int recordIndex = 0;
            for (JsonNode node : data) {
                recordIndex++;
                parseMember(node, source, recordIndex, members, failures);
            }
        }
        loadMembersV2(members, failures);
    }

    private void loadMembersV2(
            List<IngestionRecord<MemberData>> members,
            List<IngestionFailure> failures) {
        Resource resource = resourceResolver.getResource(MEMBERS_V2_RESOURCE);
        String source = "members_v2.json";
        if (!resource.exists()) {
            return;
        }
        String payload = readPayload(resource, "member", source, failures);
        if (payload == null) {
            return;
        }
        JsonNode root = parseRoot(payload, "member", source, failures);
        if (root == null) {
            return;
        }
        JsonNode data = !root.isObject() ? null : root.get("members");
        if (data == null || !data.isArray()) {
            failures.add(failure(
                    "member", source, null, payload, "Expected a JSON object with an array field named 'members'"));
            return;
        }

        int recordIndex = 0;
        for (JsonNode node : data) {
            recordIndex++;
            parseMemberV2(node, source, recordIndex, members, failures);
        }
    }

    private void loadClaims(
            List<IngestionRecord<ClaimData>> claims,
            List<IngestionFailure> failures) {
        Resource resource = resourceResolver.getResource(CLAIMS_RESOURCE);
        String source = "recent_claims.json";
        if (!resource.exists()) {
            failures.add(failure("claim", source, null, "", "Claims resource was not found"));
            return;
        }
        String payload = readPayload(resource, "claim", source, failures);
        if (payload == null) {
            return;
        }
        JsonNode root = parseRoot(payload, "claim", source, failures);
        if (root == null) {
            return;
        }
        JsonNode data = !root.isObject() ? null : root.get("data");
        if (data == null || !data.isArray()) {
            failures.add(failure(
                    "claim", source, null, payload, "Expected a JSON object with an array field named 'data'"));
            return;
        }

        int recordIndex = 0;
        for (JsonNode node : data) {
            recordIndex++;
            parseClaim(node, source, recordIndex, claims, failures);
        }
    }

    private String readPayload(
            Resource resource,
            String recordType,
            String source,
            List<IngestionFailure> failures) {
        try (var inputStream = resource.getInputStream()) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            failures.add(failure(recordType, source, null, "", errorMessage(exception)));
            return null;
        }
    }

    private JsonNode parseRoot(
            String payload,
            String recordType,
            String source,
            List<IngestionFailure> failures) {
        try {
            return objectMapper.readTree(payload);
        } catch (JacksonException exception) {
            failures.add(failure(
                    recordType, source, null, payload, "Invalid JSON: " + errorMessage(exception)));
            return null;
        }
    }

    private void parseMember(
            JsonNode node,
            String source,
            int recordIndex,
            List<IngestionRecord<MemberData>> members,
            List<IngestionFailure> failures) {
        String payload = node.toString();
        if (!node.isObject()) {
            failures.add(failure("member", source, recordIndex, payload, "Expected a JSON object"));
            return;
        }

        List<String> errors = unexpectedFields(node, MEMBER_FIELDS);
        MemberData member;
        try {
            member = objectMapper.readValue(payload, MemberData.class);
        } catch (JacksonException exception) {
            failures.add(failure(
                    "member", source, recordIndex, payload, "Invalid member structure: " + errorMessage(exception)));
            return;
        }
        member = memberWithEmptyNames(member);
        validateMember(member, node, errors, true);
        if (!errors.isEmpty()) {
            failures.add(failure("member", source, recordIndex, payload, String.join("; ", errors)));
            return;
        }
        members.add(new IngestionRecord<>(member, source, recordIndex, payload));
    }

    private void parseMemberV2(
            JsonNode node,
            String source,
            int recordIndex,
            List<IngestionRecord<MemberData>> members,
            List<IngestionFailure> failures) {
        String payload = node.toString();
        if (!node.isObject()) {
            failures.add(failure("member", source, recordIndex, payload, "Expected a JSON object"));
            return;
        }

        List<String> errors = unexpectedFields(node, MEMBER_V2_FIELDS);
        MemberV2Response response;
        try {
            response = objectMapper.readValue(payload, MemberV2Response.class);
        } catch (JacksonException exception) {
            failures.add(failure(
                    "member", source, recordIndex, payload, "Invalid member structure: " + errorMessage(exception)));
            return;
        }
        MemberData member = memberWithEmptyNames(response.toMemberData());
        JsonNode mappedNode = objectMapper.valueToTree(member);
        validateMember(member, mappedNode, errors, false);
        if (!errors.isEmpty()) {
            failures.add(failure("member", source, recordIndex, payload, String.join("; ", errors)));
            return;
        }
        members.add(new IngestionRecord<>(member, source, recordIndex, payload));
    }

    private MemberData memberWithEmptyNames(MemberData member) {
        return new MemberData(
                member.memberKey(),
                member.firstName() == null ? "" : member.firstName(),
                member.lastName() == null ? "" : member.lastName(),
                member.sex(),
                member.birthYear(),
                member.preferredLanguage(),
                member.phone(),
                member.careManager(),
                member.riskScore(),
                member.openGaps(),
                member.lastContactAt(),
                member.lastContactOutcome(),
                member.outreachConsent(),
                member.enrollmentStatus());
    }

    private void parseClaim(
            JsonNode node,
            String source,
            int recordIndex,
            List<IngestionRecord<ClaimData>> claims,
            List<IngestionFailure> failures) {
        String payload = node.toString();
        if (!node.isObject()) {
            failures.add(failure("claim", source, recordIndex, payload, "Expected a JSON object"));
            return;
        }

        List<String> errors = unexpectedFields(node, CLAIM_FIELDS);
        ClaimData claim;
        try {
            claim = objectMapper.readValue(payload, ClaimData.class);
        } catch (JacksonException exception) {
            failures.add(failure(
                    "claim", source, recordIndex, payload, "Invalid claim structure: " + errorMessage(exception)));
            return;
        }
        validateClaim(claim, node, errors);
        if (!errors.isEmpty()) {
            failures.add(failure("claim", source, recordIndex, payload, String.join("; ", errors)));
            return;
        }
        claims.add(new IngestionRecord<>(claim, source, recordIndex, payload));
    }

    private List<String> unexpectedFields(JsonNode node, Set<String> expectedFields) {
        List<String> errors = new ArrayList<>();
        for (String fieldName : node.propertyNames()) {
            if (!expectedFields.contains(fieldName)) {
                errors.add("Unexpected field '" + fieldName + "'");
            }
        }
        return errors;
    }

    private void validateMember(MemberData member, JsonNode node, List<String> errors, boolean namesRequired) {
        validateText(node, "member_key", member.memberKey(), true, 32, errors);
        validateMemberName(node, "first_name", member.firstName(), namesRequired, errors);
        validateMemberName(node, "last_name", member.lastName(), namesRequired, errors);
        validateText(node, "phone", member.phone(), true, 32, errors);
        validateText(node, "sex", member.sex(), false, 10, errors);
        validateText(node, "preferred_language", member.preferredLanguage(), false, 12, errors);
        validateText(node, "care_manager", member.careManager(), false, 100, errors);
        validateText(node, "last_contact_at", member.lastContactAt(), true, 30, errors);
        validateText(node, "last_contact_outcome", member.lastContactOutcome(), false, 50, errors);
        validateText(node, "outreach_consent", member.outreachConsent(), false, 32, errors);
        validateText(node, "enrollment_status", member.enrollmentStatus(), false, 32, errors);

        JsonNode birthYear = node.get("birth_year");
        if (member.birthYear() != null
                && (member.birthYear() < Short.MIN_VALUE || member.birthYear() > Short.MAX_VALUE)) {
            errors.add("birth_year is outside the supported SMALLINT range");
        }
        if (birthYear != null && !birthYear.isNull() && !birthYear.isIntegralNumber()) {
            errors.add("birth_year must be an integer");
        }

        JsonNode riskScore = node.get("risk_score");
        if (member.riskScore() == null) {
            errors.add("risk_score is required");
        } else if (riskScore == null || !riskScore.isNumber()) {
            errors.add("risk_score must be numeric");
        } else if (member.riskScore() < 0 || member.riskScore() > 999.999) {
            errors.add("risk_score is outside the supported DECIMAL(6, 3) range");
        }

        JsonNode openGaps = node.get("open_gaps");
        if (member.openGaps() == null || openGaps == null || !openGaps.isArray()) {
            errors.add("open_gaps must be an array");
        } else {
            int index = 0;
            for (JsonNode gap : openGaps) {
                if (!gap.isTextual() || gap.asText().isBlank()) {
                    errors.add("open_gaps[" + index + "] must be a non-blank string");
                }
                index++;
            }
        }

        if (member.phone() != null) {
            String phoneKey = member.phone().replaceAll("\\D", "");
            if (phoneKey.isEmpty()) {
                errors.add("phone must contain at least one digit");
            } else if (phoneKey.length() > 20) {
                errors.add("normalized phone exceeds the supported length");
            }
        }
        if (member.lastContactAt() != null && !member.lastContactAt().isBlank()) {
            try {
                Instant.parse(member.lastContactAt());
            } catch (DateTimeParseException exception) {
                try {
                    LocalDate.parse(member.lastContactAt());
                } catch (DateTimeParseException invalidDate) {
                    errors.add("last_contact_at must be a valid ISO-8601 instant or date");
                }
            }
        }
    }

    private void validateMemberName(
            JsonNode node,
            String field,
            String value,
            boolean required,
            List<String> errors) {
        JsonNode fieldNode = node.get(field);
        if (fieldNode == null || fieldNode.isNull()) {
            return;
        }
        validateText(node, field, value, required, 100, errors);
    }

    private void validateClaim(ClaimData claim, JsonNode node, List<String> errors) {
        validateText(node, "member_key", claim.memberKey(), true, 32, errors);
        validateText(node, "code", claim.code(), true, 50, errors);
        validateText(node, "service_date", claim.serviceDate(), true, 10, errors);
        validateText(node, "received_date", claim.receivedDate(), true, 10, errors);
        validateText(node, "note", claim.note(), false, 255, errors);
        validateDate(claim.serviceDate(), "service_date", errors);
        validateDate(claim.receivedDate(), "received_date", errors);
    }

    private void validateText(
            JsonNode node,
            String field,
            String value,
            boolean required,
            int maxLength,
            List<String> errors) {
        JsonNode fieldNode = node.get(field);
        if (fieldNode == null || fieldNode.isNull()) {
            if (required) {
                errors.add(field + " is required");
            }
            return;
        }
        if (!fieldNode.isTextual()) {
            errors.add(field + " must be a string");
            return;
        }
        if (required && (value == null || value.isBlank())) {
            errors.add(field + " must not be blank");
        }
        if (value != null && value.length() > maxLength) {
            errors.add(field + " exceeds the maximum length of " + maxLength);
        }
    }

    private void validateDate(String value, String field, List<String> errors) {
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            errors.add(field + " must be a valid ISO-8601 date");
        }
    }

    private IngestionFailure failure(
            String recordType,
            String source,
            Integer recordIndex,
            String payload,
            String reason) {
        return new IngestionFailure(
                recordType,
                source == null ? "unknown" : source,
                recordIndex,
                payload == null ? "" : payload,
                reason == null ? "Unknown ingestion failure" : reason);
    }

    private String errorMessage(Exception exception) {
        String message = exception.getMessage();
        String result = exception.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
        return result.length() <= 4000 ? result : result.substring(0, 4000);
    }

    private void beginRun(String runId) {
        ingestionStatus = new IngestionStatusResponse(
                ingestionStatus.completedRuns(),
                ingestionStatus.membersProcessedTotal(),
                ingestionStatus.claimsProcessedTotal(),
                ingestionStatus.failuresRecordedTotal(),
                runId,
                Instant.now(),
                "running",
                null,
                null,
                null);
    }

    private void recordCompletedRun(DataImportResult result) {
        ingestionStatus = new IngestionStatusResponse(
                ingestionStatus.completedRuns() + 1,
                ingestionStatus.membersProcessedTotal() + result.membersProcessed(),
                ingestionStatus.claimsProcessedTotal() + result.claimsProcessed(),
                ingestionStatus.failuresRecordedTotal() + result.failuresRecorded(),
                result.ingestionRunId(),
                Instant.now(),
                result.failuresRecorded() == 0 ? "success" : "completed_with_failures",
                result.membersProcessed(),
                result.claimsProcessed(),
                result.failuresRecorded());
    }

    private void recordFailedRun(String runId, int failuresRecorded) {
        ingestionStatus = new IngestionStatusResponse(
                ingestionStatus.completedRuns(),
                ingestionStatus.membersProcessedTotal(),
                ingestionStatus.claimsProcessedTotal(),
                ingestionStatus.failuresRecordedTotal() + failuresRecorded,
                runId,
                Instant.now(),
                "failed",
                0,
                0,
                failuresRecorded);
    }

    private record ParsedImport(
            List<IngestionRecord<MemberData>> members,
            List<IngestionRecord<ClaimData>> claims,
            List<IngestionFailure> failures) {
        private static ParsedImport empty() {
            return new ParsedImport(List.of(), List.of(), List.of());
        }
    }
}
