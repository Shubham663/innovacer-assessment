package innovacer.assessment.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record MembersResponse(
        @JsonProperty("snapshot_date") String snapshotDate,
        Integer page,
        @JsonProperty("page_size") Integer pageSize,
        @JsonProperty("total_pages") Integer totalPages,
        @JsonProperty("next_page") String nextPage,
        @JsonProperty("data") List<MemberData> members) {
}