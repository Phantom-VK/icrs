package com.college.icrs.rag;

import com.college.icrs.logging.IcrsLog;
import com.college.icrs.service.CategoryCatalogDefinitions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Removes vectors of confidential cases that earlier versions indexed. Safe to run repeatedly. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ConfidentialVectorPurge implements CommandLineRunner {

    private final VectorStore vectorStore;

    @Override
    public void run(String... args) {
        try {
            vectorStore.delete(new FilterExpressionBuilder()
                    .in("category", CategoryCatalogDefinitions.confidentialCategoryNames().toArray())
                    .build());
            log.info(IcrsLog.event("rag.confidential-purge.completed"));
        } catch (Exception e) {
            log.error(IcrsLog.event("rag.confidential-purge.failed"), e);
        }
    }
}
