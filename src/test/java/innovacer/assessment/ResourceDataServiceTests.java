package innovacer.assessment;

import innovacer.assessment.response.MemberData;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentCaptor.forClass;

class ResourceDataServiceTests {

    @Test
    void importsV2MembersIntoTheSharedMemberDataModelWithoutNames() {
        AssessmentDataRepository repository = mock(AssessmentDataRepository.class);
        when(repository.saveAll(anyList(), anyList(), anyList(), anyString()))
                .thenReturn(new IngestionSaveResult(0, 0, 0));
        ResourceDataService service = new ResourceDataService(new ObjectMapper(), repository);

        service.reimportRecordsFromResources();

        var membersCaptor = forClass(List.class);
        verify(repository).saveAll(membersCaptor.capture(), anyList(), anyList(), anyString());
        @SuppressWarnings("unchecked")
        List<IngestionRecord<MemberData>> members =
                (List<IngestionRecord<MemberData>>) membersCaptor.getValue();
        IngestionRecord<MemberData> imported = members.stream()
                .filter(record -> record.data().memberKey().equals("SYN-M-800105"))
                .findFirst()
                .orElseThrow();

        assertEquals("members_v2.json", imported.sourceResource());
        assertEquals("", imported.data().firstName());
        assertEquals("", imported.data().lastName());
        assertEquals("M", imported.data().sex());
        assertEquals("en", imported.data().preferredLanguage());
        assertEquals("Brooks T.", imported.data().careManager());
        assertEquals(List.of(), imported.data().openGaps());
        assertEquals("2026-12-01", imported.data().lastContactAt());
        assertNotNull(imported.data().riskScore());
    }
}
