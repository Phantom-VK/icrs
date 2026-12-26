package com.college.icrs.ai.triage;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Classification(String priority, String aiTitle, Double confidence) {
}
