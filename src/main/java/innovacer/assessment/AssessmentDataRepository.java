package innovacer.assessment;

import innovacer.assessment.response.ClaimData;
import innovacer.assessment.response.MemberData;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Repository
public class AssessmentDataRepository {

    private static final String UPSERT_MEMBER = """
            INSERT INTO members (
                phone, phone_key, first_name, last_name, sex, birth_year,
                preferred_language, care_manager, risk_score, open_gaps,
                last_contact_at, last_contact_outcome, outreach_consent, enrollment_status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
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
                enrollment_status = VALUES(enrollment_status)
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

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AssessmentDataRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void saveAll(List<MemberData> members, List<ClaimData> claims) {
        for (MemberData member : members) {
            String phone = requirePhone(member);
            String phoneKey = phone.replaceAll("\\D", "");
            if (phoneKey.isEmpty()) {
                throw new IllegalArgumentException("Member phone must contain at least one digit");
            }

            jdbcTemplate.update(
                    UPSERT_MEMBER,
                    phone,
                    phoneKey,
                    member.firstName(),
                    member.lastName(),
                    member.sex(),
                    member.birthYear(),
                    member.preferredLanguage(),
                    member.careManager(),
                    member.riskScore(),
                    objectMapper.writeValueAsString(member.openGaps()),
                    member.lastContactAt(),
                    member.lastContactOutcome(),
                    member.outreachConsent(),
                    member.enrollmentStatus());

            Long memberId = jdbcTemplate.queryForObject(
                    "SELECT member_id FROM members WHERE phone_key = ?",
                    Long.class,
                    phoneKey);
            jdbcTemplate.update(UPSERT_MEMBER_KEY, member.memberKey(), memberId);
        }

        for (ClaimData claim : claims) {
            List<Long> memberIds = jdbcTemplate.query(
                    "SELECT member_id FROM member_keys WHERE member_key = ?",
                    (resultSet, rowNumber) -> resultSet.getLong("member_id"),
                    claim.memberKey());
            if (memberIds.isEmpty()) {
                throw new IllegalStateException(
                        "No member mapping found for claim member_key " + claim.memberKey());
            }

            jdbcTemplate.update(
                    UPSERT_CLAIM,
                    claim.memberKey(),
                    memberIds.getFirst(),
                    claim.code(),
                    claim.serviceDate(),
                    claim.receivedDate(),
                    claim.note());
        }
    }

    private String requirePhone(MemberData member) {
        if (member.phone() == null || member.phone().isBlank()) {
            throw new IllegalArgumentException(
                    "Member " + member.memberKey() + " has no phone for identity matching");
        }
        return member.phone().trim();
    }
}
