package com.college.icrs.ai.triage;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TriageAiConfiguration {

    @Bean
    public GrievanceClassifier grievanceClassifier(ChatModel chatModel) {
        return AiServices.builder(GrievanceClassifier.class)
                .chatModel(chatModel)
                .build();
    }

    @Bean
    public GrievanceResolver grievanceResolver(ChatModel chatModel) {
        return AiServices.builder(GrievanceResolver.class)
                .chatModel(chatModel)
                .build();
    }
}
