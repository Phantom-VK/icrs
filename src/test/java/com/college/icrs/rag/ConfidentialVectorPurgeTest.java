package com.college.icrs.rag;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ConfidentialVectorPurgeTest {

    private final VectorStore vectorStore = mock(VectorStore.class);

    @Test
    void deletesVectorsOfEveryConfidentialCategory() {
        new ConfidentialVectorPurge(vectorStore).run();

        ArgumentCaptor<Filter.Expression> filter = ArgumentCaptor.forClass(Filter.Expression.class);
        verify(vectorStore).delete(filter.capture());
        assertThat(filter.getValue().toString()).contains("Discipline & Safety", "Harassment / PoSH");
    }

    @Test
    void doesNotStopTheApplicationWhenTheStoreIsUnavailable() {
        doThrow(new IllegalStateException("down")).when(vectorStore).delete(any(Filter.Expression.class));

        assertThatNoException().isThrownBy(() -> new ConfidentialVectorPurge(vectorStore).run());
    }
}
