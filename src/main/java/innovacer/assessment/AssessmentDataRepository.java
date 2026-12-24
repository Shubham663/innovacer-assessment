package innovacer.assessment;

import innovacer.assessment.response.ClaimData;
import innovacer.assessment.response.AssessmentDataResponse;
import innovacer.assessment.response.ClaimRecord;
import innovacer.assessment.response.MemberData;
import innovacer.assessment.response.MemberRecord;
import innovacer.assessment.response.IngestionFailureRecord;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.BatchUpdateException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class AssessmentDataRepository {

    private static final String CASCADIA_TENANT_NAME = "Cascadia";
    private static final BigDecimal SECONDS_PER_WEEK = BigDecimal.valueOf(604_800);
    private static final int EPOCH_WEEKS_SCALE = 12;

    private static final String UPSERT_MEMBER = """
            INSERT INTO members (
                tenant_id, phone, phone_key, first_name, last_name, sex, birth_year,
                preferred_language, care_manager, risk_score, open_gaps,
                last_contact_at, last_contact_outcome, outreach_consent, enrollment_status,
                weeks_since_last_contact, ranking_key
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                tenant_id = VALUES(tenant_id),
                phone = VALUES(phone),
                first_name = VALUES(first_name),
                last_name = VALUES(last_name),
                sex = VALUES(sex),
                birth_year = VALUES(birth_year),
                preferred_language = VALUES(preferred_language),
                care_manager = VALUES(care_manager),
                risk_score = VALUES(risk_score),
                open_gaps = VALUES(open_gaps),
                last_contact_at = VALUES(last_contact_at),
                last_contact_outcome = VALUES(last_contact_outcome),
                outreach_consent = VALUES(outreach_consent),
                enrollment_status = VALUES(enrollment_status),
                weeks_since_last_contact = VALUES(weeks_since_last_contact),
                ranking_key = VALUES(ranking_key)
            """;

    private static final String UPSERT_MEMBER_KEY = """
            INSERT INTO member_keys (member_key, member_id)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE member_id = VALUES(member_id)
            """;

    private static final String UPSERT_CLAIM = """
            INSERT INTO claims (member_key, member_id, code, service_date, received_date, note)
            VALUES (?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE member_id = VALUES(member_id), note = VALUES(note)
            """;

    private static final String INSERT_INGESTION_FAILURE = """
            INSERT INTO ingestion_failures (
                ingestion_run_id, record_type, source_resource, record_index, payload, failure_reason
            ) VALUES (?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AssessmentDataRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public AssessmentDataResponse getAllData() {
        return new AssessmentDataResponse(readMembers(), readClaims());
    }

    @Transactional(readOnly = true)
    public List<IngestionFailureRecord> getIngestionFailures() {
        String sql = """
                SELECT failure_id, ingestion_run_id, record_type, source_resource,
                       record_index, payload, failure_reason, failed_at
                FROM ingestion_failures
                ORDER BY failed_at DESC, failure_id DESC
                """;
        return jdbcTemplate.query(sql, (resultSet, rowNumber) ->
                new IngestionFailureRecord(
                        resultSet.getLong("failure_id"),
                        resultSet.getString("ingestion_run_id"),
                        resultSet.getString("record_type"),
                        resultSet.getString("source_resource"),
                        resultSet.getObject("record_index", Integer.class),
                        resultSet.getString("payload"),
                        resultSet.getString("failure_reason"),
                        resultSet.getTimestamp("failed_at").toInstant()));
    }

    @Transactional(readOnly = true)
    public Optional<MemberRecord> getMemberByKey(String memberKey) {
        String sql = """
                SELECT m.member_id,
                       COALESCE(
                           (SELECT JSON_ARRAYAGG(mk.member_key)
                            FROM member_keys mk
                            WHERE mk.member_id = m.member_id),
                           JSON_ARRAY()
                       ) AS member_keys,
                       m.first_name, m.last_name, m.sex, m.birth_year,
                       m.preferred_language, m.phone, m.care_manager, m.risk_score,
                       m.open_gaps, m.last_contact_at, m.last_contact_outcome,
                       m.outreach_consent, m.enrollment_status
                FROM member_keys requested_key
                JOIN members m ON m.member_id = requested_key.member_id
                WHERE requested_key.member_key = ?
                """;
        return jdbcTemplate.query(sql, (resultSet, rowNumber) -> new MemberRecord(
                resultSet.getLong("member_id"),
                readStringArray(resultSet.getString("member_keys")),
                resultSet.getString("first_name"),
                resultSet.getString("last_name"),
                resultSet.getString("sex"),
                resultSet.getObject("birth_year", Integer.class),
                resultSet.getString("preferred_language"),
                resultSet.getString("phone"),
                resultSet.getString("care_manager"),
                resultSet.getObject("risk_score", Double.class),
                readStringArray(resultSet.getString("open_gaps")),
                resultSet.getString("last_contact_at"),
                resultSet.getString("last_contact_outcome"),
                resultSet.getString("outreach_consent"),
                resultSet.getString("enrollment_status")),
                memberKey).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<MemberRecord> getMembersByCareManager(String careManager, String name) {
        Long tenantId = getCascadiaTenantId();
        String nameCondition = name == null
                ? ""
                : " AND CONCAT(first_name, ' ', last_name) = ?";
        String sql = """
                WITH top_members AS (
                    SELECT member_id, ranking_key
                    FROM members
                    WHERE tenant_id = ? AND care_manager = ?
                """ + nameCondition + """
                    ORDER BY ranking_key DESC, member_id
                    LIMIT 12
                )
                SELECT m.member_id,
                       COALESCE(
                           (SELECT JSON_ARRAYAGG(mk.member_key)
                            FROM member_keys mk
                            WHERE mk.member_id = m.member_id),
                           JSON_ARRAY()
                       ) AS member_keys,
                       m.first_name, m.last_name, m.sex, m.birth_year,
                       m.preferred_language, m.phone, m.care_manager, m.risk_score,
                       m.open_gaps, m.last_contact_at, m.last_contact_outcome,
                       m.outreach_consent, m.enrollment_status
                FROM top_members ranked
                JOIN members m ON m.member_id = ranked.member_id
                ORDER BY ranked.ranking_key DESC, ranked.member_id
                """;
        Object[] queryParameters = name == null
                ? new Object[]{tenantId, careManager}
                : new Object[]{tenantId, careManager, name};
        return jdbcTemplate.query(sql, (resultSet, rowNumber) -> new MemberRecord(
                    resultSet.getLong("member_id"),
                    readStringArray(resultSet.getString("member_keys")),
                    resultSet.getString("first_name"),
                    resultSet.getString("last_name"),
                    resultSet.getString("sex"),
                    resultSet.getObject("birth_year", Integer.class),
                    resultSet.getString("preferred_language"),
                    resultSet.getString("phone"),
                    resultSet.getString("care_manager"),
                    resultSet.getObject("risk_score", Double.class),
                    readStringArray(resultSet.getString("open_gaps")),
                    resultSet.getString("last_contact_at"),
                    resultSet.getString("last_contact_outcome"),
                    resultSet.getString("outreach_consent"),
                    resultSet.getString("enrollment_status")),
                queryParameters);
    }

    @Transactional
    public IngestionSaveResult saveAll(
            List<IngestionRecord<MemberData>> members,
            List<IngestionRecord<ClaimData>> claims,
            List<IngestionFailure> failures,
            String ingestionRunId) {
        Instant asOf = Instant.now();
        Long tenantId = getCascadiaTenantId();
        List<IngestionFailure> allFailures = new ArrayList<>(failures);
        int membersProcessed = 0;
        for (IngestionRecord<MemberData> memberRecord : members) {
            MemberData member = memberRecord.data();
            String phone = member.phone() == null ? "" : member.phone().trim();
            String phoneKey = phone.replaceAll("\\D", "");
            String firstName = member.firstName() == null ? "" : member.firstName();
            String lastName = member.lastName() == null ? "" : member.lastName();
            if (member.memberKey() == null || member.memberKey().isBlank()
                    || phone.length() > 32 || phoneKey.isEmpty() || phoneKey.length() > 20) {
                allFailures.add(new IngestionFailure(
                        "member",
                        memberRecord.sourceResource(),
                        memberRecord.recordIndex(),
                        memberRecord.payload(),
                        "Required member fields are missing or phone is invalid"));
                continue;
            }
            RankingMetrics ranking;
            try {
                ranking = calculateRanking(member, asOf);
            } catch (IllegalArgumentException exception) {
                allFailures.add(new IngestionFailure(
                        "member",
                        memberRecord.sourceResource(),
                        memberRecord.recordIndex(),
                        memberRecord.payload(),
                        exception.getMessage()));
                continue;
            }

            jdbcTemplate.update(
                    UPSERT_MEMBER,
                    tenantId,
                    phone,
                    phoneKey,
                    firstName,
                    lastName,
                    member.sex(),
                    member.birthYear(),
                    member.preferredLanguage(),
                    member.careManager(),
                    member.riskScore(),
                    objectMapper.writeValueAsString(member.openGaps()),
                    member.lastContactAt(),
                    member.lastContactOutcome(),
                    member.outreachConsent(),
                    member.enrollmentStatus(),
                    ranking.weeksSinceLastContact(),
                    ranking.rankingKey());

            Long memberId = jdbcTemplate.queryForObject(
                    "SELECT member_id FROM members WHERE phone_key = ?",
                    Long.class,
                    phoneKey);
            jdbcTemplate.update(UPSERT_MEMBER_KEY, member.memberKey(), memberId);
            membersProcessed++;
        }

        Map<String, Long> memberIdsByKey = jdbcTemplate.query(
                "SELECT member_key, member_id FROM member_keys",
                resultSet -> {
                    Map<String, Long> memberIds = new HashMap<>();
                    while (resultSet.next()) {
                        memberIds.put(
                                resultSet.getString("member_key"),
                                resultSet.getLong("member_id"));
                    }
                    return memberIds;
                });

        List<IngestionRecord<ClaimData>> claimsToInsert = new ArrayList<>(claims.size());
        Map<String, Long> claimMemberIds = new HashMap<>();
        for (IngestionRecord<ClaimData> claimRecord : claims) {
            ClaimData claim = claimRecord.data();
            Long memberId = memberIdsByKey.get(claim.memberKey());
            if (memberId == null) {
                allFailures.add(new IngestionFailure(
                        "claim",
                        claimRecord.sourceResource(),
                        claimRecord.recordIndex(),
                        claimRecord.payload(),
                        "No member mapping found for member_key " + claim.memberKey()));
                continue;
            }
            claimsToInsert.add(claimRecord);
            claimMemberIds.put(claimRecordKey(claimRecord), memberId);
        }
        int claimsProcessed = insertClaims(claimsToInsert, claimMemberIds, allFailures);
        insertFailures(ingestionRunId, allFailures);
        return new IngestionSaveResult(membersProcessed, claimsProcessed, allFailures.size());
    }

    private int insertClaims(
            List<IngestionRecord<ClaimData>> claims,
            Map<String, Long> memberIds,
            List<IngestionFailure> failures) {
        if (claims.isEmpty()) {
            return 0;
        }

        List<Object[]> claimValues = claims.stream()
                .map(record -> claimValues(record.data(), memberIds.get(claimRecordKey(record))))
                .toList();
        int[] updateCounts;
        String batchFailureReason = null;
        try {
            updateCounts = jdbcTemplate.batchUpdate(UPSERT_CLAIM, claimValues);
        } catch (DataAccessException exception) {
            updateCounts = batchUpdateCounts(exception);
            batchFailureReason = "Batch update failed: " + exception.getMessage();
        }

        List<Integer> retryIndexes = new ArrayList<>();
        int processed = 0;
        for (int index = 0; index < claims.size(); index++) {
            if (updateCounts == null
                    || index >= updateCounts.length
                    || updateCounts[index] == Statement.EXECUTE_FAILED) {
                retryIndexes.add(index);
                continue;
            }
            processed++;
        }
        if (!retryIndexes.isEmpty() && batchFailureReason == null) {
            batchFailureReason = "Batch update did not confirm every claim";
        }

        for (int index : retryIndexes) {
            IngestionRecord<ClaimData> claimRecord = claims.get(index);
            try {
                jdbcTemplate.update(
                        UPSERT_CLAIM,
                        claimValues(claimRecord.data(), memberIds.get(claimRecordKey(claimRecord))));
                processed++;
            } catch (DataAccessException exception) {
                failures.add(new IngestionFailure(
                        "claim",
                        claimRecord.sourceResource(),
                        claimRecord.recordIndex(),
                        claimRecord.payload(),
                        "Claim database upsert failed after batch retry: "
                                + exception.getMessage()
                                + (batchFailureReason == null ? "" : "; " + batchFailureReason)));
            }
        }
        return processed;
    }

    private int[] batchUpdateCounts(DataAccessException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof BatchUpdateException batchException) {
                return batchException.getUpdateCounts();
            }
            if (cause instanceof SQLException sqlException) {
                for (SQLException next = sqlException.getNextException();
                     next != null;
                     next = next.getNextException()) {
                    if (next instanceof BatchUpdateException batchException) {
                        return batchException.getUpdateCounts();
                    }
                }
            }
        }
        return null;
    }

    private Object[] claimValues(ClaimData claim, Long memberId) {
        return new Object[]{
                claim.memberKey(),
                memberId,
                claim.code(),
                claim.serviceDate(),
                claim.receivedDate(),
                claim.note()
        };
    }

    private String claimRecordKey(IngestionRecord<ClaimData> claimRecord) {
        return claimRecord.sourceResource() + ":" + claimRecord.recordIndex();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveFailures(String ingestionRunId, List<IngestionFailure> failures) {
        insertFailures(ingestionRunId, failures);
    }

    private void insertFailures(String ingestionRunId, List<IngestionFailure> failures) {
        if (failures.isEmpty()) {
            return;
        }
        List<Object[]> failureValues = new ArrayList<>(failures.size());
        for (IngestionFailure failure : failures) {
            failureValues.add(new Object[]{
                    ingestionRunId,
                    failure.recordType(),
                    failure.sourceResource(),
                    failure.recordIndex(),
                    failure.payload(),
                    failure.failureReason()
            });
        }
        jdbcTemplate.batchUpdate(INSERT_INGESTION_FAILURE, failureValues);
    }

    private Long getCascadiaTenantId() {
        return jdbcTemplate.queryForObject(
                "SELECT tenant_id FROM tenants WHERE tenant_name = ?",
                Long.class,
                CASCADIA_TENANT_NAME);
    }

    private RankingMetrics calculateRanking(MemberData member, Instant asOf) {
        if (member.riskScore() == null) {
            throw new IllegalArgumentException(
                    "Member " + member.memberKey() + " has no risk_score for ranking");
        }
        if (member.openGaps() == null) {
            throw new IllegalArgumentException(
                    "Member " + member.memberKey() + " has no open_gaps for ranking");
        }
        if (member.lastContactAt() == null || member.lastContactAt().isBlank()) {
            throw new IllegalArgumentException(
                    "Member " + member.memberKey() + " has no last_contact_at for ranking");
        }

        Instant lastContact;
        try {
            try {
                lastContact = Instant.parse(member.lastContactAt());
            } catch (DateTimeParseException exception) {
                lastContact = LocalDate.parse(member.lastContactAt()).atStartOfDay().toInstant(ZoneOffset.UTC);
            }
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(
                    "Member " + member.memberKey() + " has an invalid last_contact_at", exception);
        }

        BigDecimal contactEpochWeeks = epochWeeks(lastContact);
        BigDecimal weeksSinceLastContact = epochWeeks(asOf).subtract(contactEpochWeeks);
        BigDecimal rankingKey = BigDecimal.valueOf(member.riskScore())
                .multiply(BigDecimal.valueOf(member.openGaps().size()))
                .subtract(contactEpochWeeks);
        return new RankingMetrics(
                weeksSinceLastContact,
                rankingKey);
    }

    private BigDecimal epochWeeks(Instant instant) {
        BigDecimal epochSeconds = BigDecimal.valueOf(instant.getEpochSecond())
                .add(BigDecimal.valueOf(instant.getNano(), 9));
        return epochSeconds.divide(SECONDS_PER_WEEK, EPOCH_WEEKS_SCALE, RoundingMode.HALF_UP);
    }

    private record RankingMetrics(BigDecimal weeksSinceLastContact, BigDecimal rankingKey) {
    }

    private List<MemberRecord> readMembers() {
        String sql = """
                SELECT m.member_id, mk.member_key, m.first_name, m.last_name, m.sex,
                       m.birth_year, m.preferred_language, m.phone, m.care_manager,
                       m.risk_score, m.open_gaps, m.last_contact_at, m.last_contact_outcome,
                       m.outreach_consent, m.enrollment_status
                FROM members m
                LEFT JOIN member_keys mk ON mk.member_id = m.member_id
                ORDER BY m.member_id, mk.member_key
                """;
        return jdbcTemplate.query(sql, this::mapMembers);
    }

    private List<MemberRecord> mapMembers(ResultSet resultSet) throws SQLException {
        Map<Long, MemberAccumulator> membersById = new LinkedHashMap<>();
        while (resultSet.next()) {
            long memberId = resultSet.getLong("member_id");
            MemberAccumulator member = membersById.get(memberId);
            if (member == null) {
                member = readMember(resultSet, memberId);
                membersById.put(memberId, member);
            }
            String memberKey = resultSet.getString("member_key");
            if (memberKey != null) {
                member.memberKeys.add(memberKey);
            }
        }
        return membersById.values().stream()
                .map(MemberAccumulator::toRecord)
                .toList();
    }

    private MemberAccumulator readMember(ResultSet resultSet, long memberId) throws SQLException {
        return new MemberAccumulator(
                memberId,
                resultSet.getString("first_name"),
                resultSet.getString("last_name"),
                resultSet.getString("sex"),
                resultSet.getObject("birth_year", Integer.class),
                resultSet.getString("preferred_language"),
                resultSet.getString("phone"),
                resultSet.getString("care_manager"),
                resultSet.getObject("risk_score", Double.class),
                readStringArray(resultSet.getString("open_gaps")),
                resultSet.getString("last_contact_at"),
                resultSet.getString("last_contact_outcome"),
                resultSet.getString("outreach_consent"),
                resultSet.getString("enrollment_status"));
    }

    private List<String> readStringArray(String json) {
        String[] values = objectMapper.readValue(json, String[].class);
        return List.copyOf(Arrays.asList(values));
    }

    private List<ClaimRecord> readClaims() {
        String sql = """
                SELECT claim_id, member_key, member_id, code, service_date, received_date, note
                FROM claims
                ORDER BY claim_id
                """;
        return jdbcTemplate.query(sql, (resultSet, rowNumber) -> new ClaimRecord(
                resultSet.getLong("claim_id"),
                resultSet.getString("member_key"),
                resultSet.getLong("member_id"),
                resultSet.getString("code"),
                resultSet.getString("service_date"),
                resultSet.getString("received_date"),
                resultSet.getString("note")));
    }

    private static final class MemberAccumulator {
        private final long memberId;
        private final List<String> memberKeys = new ArrayList<>();
        private final String firstName;
        private final String lastName;
        private final String sex;
        private final Integer birthYear;
        private final String preferredLanguage;
        private final String phone;
        private final String careManager;
        private final Double riskScore;
        private final List<String> openGaps;
        private final String lastContactAt;
        private final String lastContactOutcome;
        private final String outreachConsent;
        private final String enrollmentStatus;

        private MemberAccumulator(
                long memberId,
                String firstName,
                String lastName,
                String sex,
                Integer birthYear,
                String preferredLanguage,
                String phone,
                String careManager,
                Double riskScore,
                List<String> openGaps,
                String lastContactAt,
                String lastContactOutcome,
                String outreachConsent,
                String enrollmentStatus) {
            this.memberId = memberId;
            this.firstName = firstName;
            this.lastName = lastName;
            this.sex = sex;
            this.birthYear = birthYear;
            this.preferredLanguage = preferredLanguage;
            this.phone = phone;
            this.careManager = careManager;
            this.riskScore = riskScore;
            this.openGaps = openGaps;
            this.lastContactAt = lastContactAt;
            this.lastContactOutcome = lastContactOutcome;
            this.outreachConsent = outreachConsent;
            this.enrollmentStatus = enrollmentStatus;
        }

        private MemberRecord toRecord() {
            return new MemberRecord(
                    memberId,
                    List.copyOf(memberKeys),
                    firstName,
                    lastName,
                    sex,
                    birthYear,
                    preferredLanguage,
                    phone,
                    careManager,
                    riskScore,
                    openGaps,
                    lastContactAt,
                    lastContactOutcome,
                    outreachConsent,
                    enrollmentStatus);
        }
    }
}
