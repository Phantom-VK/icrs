package com.college.icrs.rag;

import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.repository.GrievanceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RagServiceTest {

    @Test
    void neverReturnsConfidentialCases() {
        VectorStore vectorStore = mock(VectorStore.class);
        GrievanceRepository repository = mock(GrievanceRepository.class);
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        when(embeddingService.buildEmbeddingText(any())).thenReturn("query");
        when(repository.findById(1L)).thenReturn(Optional.of(stored(1L, "Discipline & Safety", true)));
        when(repository.findById(2L)).thenReturn(Optional.of(stored(2L, "IT Support", false)));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                new Document("1", "text", Map.of("grievanceId", 1L)),
                new Document("hist-posh", "text", Map.of(
                        "title", "Imported", "category", "harassment / posh", "source", "manual-import")),
                new Document("2", "text", Map.of("grievanceId", 2L))));

        RagService service = new RagService(vectorStore, new IcrsProperties(), embeddingService, repository,
                mock(ResolvedGrievanceCommentSummaryService.class));

        assertThat(service.retrieveSimilar(stored(9L, "IT Support", false)))
                .extracting(RagService.GrievanceContext::getReferenceId)
                .containsExactly("2");
    }

    @Test
    void includesTheCommentSummaryOfStoredGrievances() {
        VectorStore vectorStore = mock(VectorStore.class);
        GrievanceRepository repository = mock(GrievanceRepository.class);
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        ResolvedGrievanceCommentSummaryService summaries = mock(ResolvedGrievanceCommentSummaryService.class);
        Grievance resolved = stored(2L, "IT Support", false);
        when(embeddingService.buildEmbeddingText(any())).thenReturn("query");
        when(repository.findById(2L)).thenReturn(Optional.of(resolved));
        when(summaries.summarizeForEmbedding(resolved)).thenReturn("Faculty: Router replaced.");
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                new Document("2", "text", Map.of("grievanceId", 2L, "commentSummary", "Dr Rao: Router replaced."))));

        RagService service = new RagService(vectorStore, new IcrsProperties(), embeddingService, repository, summaries);

        assertThat(service.retrieveSimilar(stored(9L, "IT Support", false)))
                .extracting(RagService.GrievanceContext::getCommentSummary)
                .containsExactly("Faculty: Router replaced.");
    }

    private Grievance stored(long id, String categoryName, boolean sensitive) {
        Category category = new Category();
        category.setName(categoryName);
        category.setSensitive(sensitive);

        Grievance grievance = new Grievance();
        grievance.setId(id);
        grievance.setTitle("Title");
        grievance.setDescription("Description");
        grievance.setCategory(category);
        return grievance;
    }
}
