package com.college.icrs.ai.triage;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Resolution(Boolean autoResolve, String resolutionText, String internalComment, Double confidence) {
}
