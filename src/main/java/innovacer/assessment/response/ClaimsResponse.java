package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record ClaimsResponse(@JsonProperty("data") List<ClaimData> claims) {
}
