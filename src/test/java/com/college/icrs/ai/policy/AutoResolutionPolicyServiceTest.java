package com.college.icrs.ai.policy;

import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Subcategory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AutoResolutionPolicyServiceTest {

    private final AutoResolutionPolicyService service = new AutoResolutionPolicyService(new ObjectMapper());

    @Test
    void matchesPhraseWithinTheConfiguredCategoryAndSubcategory() {
        assertThat(service.supportsRoutineAutoResolve(
                grievance("Administrative", "Certificates", "I need a new ID card"))).isTrue();
    }

    @Test
    void ignoresThePhraseInAnotherCategory() {
        assertThat(service.supportsRoutineAutoResolve(
                grievance("Academic", "Grades", "I need a new ID card"))).isFalse();
    }

    @Test
    void doesNotMatchUnrelatedText() {
        assertThat(service.supportsRoutineAutoResolve(
                grievance("Administrative", "Certificates", "Please update my address"))).isFalse();
    }

    @Test
    void requiresASubcategory() {
        Grievance grievance = grievance("Administrative", "Certificates", "I need a new ID card");
        grievance.setSubcategory(null);

        assertThat(service.supportsRoutineAutoResolve(grievance)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "Maintenance, Electricity not working in my block",
            "Mess, The mess served unhygienic food",
            "Mess, Students got food poisoning after dinner"
    })
    void leavesSafetyComplaintsToStaff(String subcategory, String description) {
        assertThat(service.supportsRoutineAutoResolve(
                grievance("Hostel & Accommodation", subcategory, description))).isFalse();
    }

    private Grievance grievance(String categoryName, String subcategoryName, String description) {
        Category category = new Category();
        category.setName(categoryName);
        Subcategory subcategory = new Subcategory();
        subcategory.setName(subcategoryName);

        Grievance grievance = new Grievance();
        grievance.setTitle("Request");
        grievance.setDescription(description);
        grievance.setCategory(category);
        grievance.setSubcategory(subcategory);
        return grievance;
    }
}
