package innovacer.assessment;

import innovacer.assessment.response.ClaimsResponse;
import innovacer.assessment.response.AssessmentDataResponse;
import innovacer.assessment.response.ClaimData;
import innovacer.assessment.response.MemberData;
import innovacer.assessment.response.MembersResponse;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

@Component
public class ResourceDataService implements CommandLineRunner {

    private static final String MEMBERS_RESOURCE_PATTERN = "classpath*:members_page_*.json";
    private static final String CLAIMS_RESOURCE = "classpath:recent_claims.json";

    private final ResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();
    private final ObjectMapper objectMapper;
    private final AssessmentDataRepository assessmentDataRepository;
    private final List<MembersResponse> memberPages;
    private final ClaimsResponse claimsResponse;

    public ResourceDataService(
            ObjectMapper objectMapper,
            AssessmentDataRepository assessmentDataRepository) throws IOException {
        this.objectMapper = objectMapper;
        this.assessmentDataRepository = assessmentDataRepository;
        this.memberPages = loadMembers();
        this.claimsResponse = loadClaims();
    }

    public AssessmentDataResponse getAllData() {
        return new AssessmentDataResponse(memberPages, claimsResponse.claims());
    }

    @Override
    public void run(String... args) {
        List<MemberData> members = memberPages.stream()
                .flatMap(response -> response.members().stream())
                .toList();
        assessmentDataRepository.saveAll(members, claimsResponse.claims());
        System.out.printf("Saved %d members and %d claims to MySQL.%n", members.size(), claimsResponse.claims().size());
    }

    private List<MembersResponse> loadMembers() throws IOException {
        Resource[] resources = resourceResolver.getResources(MEMBERS_RESOURCE_PATTERN);
        Arrays.sort(resources, Comparator.comparing(Resource::getFilename));

        if (resources.length == 0) {
            throw new IllegalStateException("No member page resources found");
        }

        List<MembersResponse> pages = new ArrayList<>(resources.length);
        for (Resource resource : resources) {
            try (var inputStream = resource.getInputStream()) {
                pages.add(objectMapper.readValue(inputStream, MembersResponse.class));
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Failed to read member page resource " + resource.getFilename(), exception);
            }
        }
        return List.copyOf(pages);
    }

    private ClaimsResponse loadClaims() throws IOException {
        Resource resource = resourceResolver.getResource(CLAIMS_RESOURCE);
        if (!resource.exists()) {
            throw new IllegalStateException("Claims resource not found: " + CLAIMS_RESOURCE);
        }

        try (var inputStream = resource.getInputStream()) {
            return objectMapper.readValue(inputStream, ClaimsResponse.class);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to read claims resource " + CLAIMS_RESOURCE, exception);
        }
    }
}
