package innovacer.assessment;

import innovacer.assessment.response.ClaimData;
import innovacer.assessment.response.MemberData;
import innovacer.assessment.response.MemberRecord;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AssessmentDataRepositoryTests {

    private JdbcTemplate jdbcTemplate;
    private AssessmentDataRepository repository;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbcTemplate = new JdbcTemplate(dataSource);
        createTables();
        repository = new AssessmentDataRepository(jdbcTemplate, new ObjectMapper());
    }

    @Test
    void mergesMembersSharingNormalizedPhoneAndKeepsBothMemberKeys() {
        saveMember(member("SYN-M-1", "Original", "(555) 010-2000", "2026-12-01T00:00:00Z"));
        saveMember(member("SYN-M-2", "Updated", "5550102000", "2026-12-02T00:00:00Z"));

        assertEquals(1, count("members"));
        assertEquals("Updated", jdbcTemplate.queryForObject(
                "SELECT first_name FROM members", String.class));
        assertEquals(2, count("member_keys"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT member_id) FROM member_keys", Integer.class));
    }

    @Test
    void reprocessingSameMemberAndClaimIsIdempotent() {
        MemberData member = member("SYN-M-3", "Malik", "5550103000", "2026-12-01T00:00:00Z");
        ClaimData claim = new ClaimData("SYN-M-3", "CBP", "2026-12-01", "2026-12-03", "closes_gap");

        save(List.of(member), List.of(claim));
        save(List.of(member), List.of(claim));

        assertEquals(1, count("members"));
        assertEquals(1, count("member_keys"));
        assertEquals(1, count("claims"));
    }

    @Test
    void storesNullNamesAsEmptyStringsWithoutRecordingAFailure() {
        MemberData member = new MemberData(
                "SYN-M-NULL-NAMES",
                null,
                null,
                "F",
                1942,
                "en",
                "5550109999",
                "Huang J.",
                0.7,
                List.of("CBP"),
                "2026-12-01T00:00:00Z",
                "reached",
                "granted",
                "active");
        IngestionSaveResult result = repository.saveAll(
                List.of(new IngestionRecord<>(member, "test-members.json", 1, "{}")),
                List.of(),
                List.of(),
                UUID.randomUUID().toString());

        assertEquals(1, result.membersProcessed());
        assertEquals(0, result.failuresRecorded());
        assertEquals("", jdbcTemplate.queryForObject("SELECT first_name FROM members", String.class));
        assertEquals("", jdbcTemplate.queryForObject("SELECT last_name FROM members", String.class));
    }

    @Test
    void returnsMembersInDescendingPriorityOrder() {
        saveMember(member("SYN-M-OLD", "Old", "5550104001", "2020-01-01T00:00:00Z", 0.1, List.of("A")));
        saveMember(member("SYN-M-MID", "Middle", "5550104002", "2026-12-20T00:00:00Z", 2.0,
                List.of("A", "B", "C")));
        saveMember(member("SYN-M-NEW", "Recent", "5550104003", "2026-12-22T00:00:00Z", 1.0, List.of("A")));

        List<MemberRecord> ranked = repository.getMembersByCareManager("Huang J.", null);

        assertEquals(
                List.of("SYN-M-OLD", "SYN-M-MID", "SYN-M-NEW"),
                ranked.stream().map(record -> record.memberKeys().getFirst()).toList());
    }

    private void saveMember(MemberData member) {
        save(List.of(member), List.of());
    }

    private void save(List<MemberData> members, List<ClaimData> claims) {
        List<IngestionRecord<MemberData>> memberRecords = members.stream()
                .map(member -> new IngestionRecord<>(member, "test-members.json", 1, "{}"))
                .toList();
        List<IngestionRecord<ClaimData>> claimRecords = claims.stream()
                .map(claim -> new IngestionRecord<>(claim, "test-claims.json", 1, "{}"))
                .toList();
        repository.saveAll(memberRecords, claimRecords, List.of(), UUID.randomUUID().toString());
    }

    private MemberData member(String key, String firstName, String phone, String lastContactAt) {
        return member(key, firstName, phone, lastContactAt, 0.7, List.of("CBP"));
    }

    private MemberData member(
            String key,
            String firstName,
            String phone,
            String lastContactAt,
            double riskScore,
            List<String> openGaps) {
        return new MemberData(
                key,
                firstName,
                "Example",
                "F",
                1942,
                "en",
                phone,
                "Huang J.",
                riskScore,
                openGaps,
                lastContactAt,
                "wrong_number",
                "granted",
                "active");
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private void createTables() {
        jdbcTemplate.execute("""
                CREATE TABLE tenants (
                    tenant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    tenant_name VARCHAR(100) NOT NULL UNIQUE
                )
                """);
        jdbcTemplate.update("INSERT INTO tenants (tenant_id, tenant_name) VALUES (1, 'Cascadia')");
        jdbcTemplate.execute("""
                CREATE TABLE members (
                    member_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    tenant_id BIGINT NOT NULL,
                    phone VARCHAR(32) NOT NULL,
                    phone_key VARCHAR(20) NOT NULL UNIQUE,
                    first_name VARCHAR(100) NOT NULL,
                    last_name VARCHAR(100) NOT NULL,
                    sex VARCHAR(10),
                    birth_year SMALLINT,
                    preferred_language VARCHAR(12),
                    care_manager VARCHAR(100),
                    risk_score DECIMAL(6, 3),
                    open_gaps VARCHAR(1000) NOT NULL,
                    last_contact_at VARCHAR(30),
                    last_contact_outcome VARCHAR(50),
                    outreach_consent VARCHAR(32),
                    enrollment_status VARCHAR(32),
                    weeks_since_last_contact DECIMAL(18, 6) NOT NULL,
                    ranking_key DECIMAL(24, 12) NOT NULL
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE member_keys (
                    member_key VARCHAR(32) PRIMARY KEY,
                    member_id BIGINT NOT NULL,
                    UNIQUE (member_key, member_id),
                    FOREIGN KEY (member_id) REFERENCES members (member_id)
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE claims (
                    claim_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    member_key VARCHAR(32) NOT NULL,
                    member_id BIGINT NOT NULL,
                    code VARCHAR(50) NOT NULL,
                    service_date CHAR(10) NOT NULL,
                    received_date CHAR(10) NOT NULL,
                    note VARCHAR(255),
                    UNIQUE (member_key, code, service_date, received_date),
                    FOREIGN KEY (member_key, member_id) REFERENCES member_keys (member_key, member_id)
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE ingestion_failures (
                    failure_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    ingestion_run_id CHAR(36) NOT NULL,
                    record_type VARCHAR(10) NOT NULL,
                    source_resource VARCHAR(255) NOT NULL,
                    record_index INT,
                    payload LONGTEXT NOT NULL,
                    failure_reason TEXT NOT NULL,
                    failed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
    }
}
