package com.college.icrs.ai.triage;

import com.college.icrs.model.Sentiment;
import com.college.icrs.model.Status;

/** Everything read about a grievance before the model calls, so no database session is held during them. */
public record TriageContext(
        long grievanceId,
        Status statusAtStart,
        String title,
        String description,
        String category,
        String subcategory,
        boolean sensitive,
        boolean hideIdentity,
        Sentiment sentiment,
        String sentimentModelName,
        String similarCases,
        String officeGuidance
) {

    String policySignals() {
        return "- sensitiveCategory: %s\n- hideIdentity: %s".formatted(sensitive, hideIdentity);
    }
}
