package com.college.icrs.utils;

import com.college.icrs.dto.GrievanceResponseDTO;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.User;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrievanceMapperTest {

    private final GrievanceMapper mapper = new GrievanceMapper();

    @Test
    void masksTheStudentForHiddenIdentityCategories() {
        GrievanceResponseDTO dto = mapper.toDTO(grievance(true), true);

        assertThat(dto.isIdentityHidden()).isTrue();
        assertThat(dto.getStudentName()).isNull();
        assertThat(dto.getRegistrationNumber()).isNull();
        assertThat(dto.getMaskedRegistrationNumber()).isEqualTo("Hidden for compliance");
    }

    @Test
    void showsTheStudentForOrdinaryCategories() {
        GrievanceResponseDTO dto = mapper.toDTO(grievance(false), true);

        assertThat(dto.isIdentityHidden()).isFalse();
        assertThat(dto.getStudentName()).isNotBlank();
        assertThat(dto.getRegistrationNumber()).isEqualTo("REG-1");
    }

    private Grievance grievance(boolean hideIdentity) {
        Category category = new Category();
        category.setName(hideIdentity ? "Harassment / PoSH" : "IT Support");
        category.setHideIdentity(hideIdentity);

        Grievance grievance = new Grievance();
        grievance.setTitle("Title");
        grievance.setDescription("Description");
        grievance.setCategory(category);
        grievance.setRegistrationNumber("REG-1");
        grievance.setStudent(User.builder().email("student@college.edu").username("Asha").build());
        return grievance;
    }
}
