package com.college.icrs.utils;

import com.college.icrs.dto.GrievanceResponseDTO;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.StatusHistory;
import com.college.icrs.model.User;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GrievanceMapperTest {

    private final GrievanceMapper mapper = new GrievanceMapper();

    @Test
    void masksTheStudentForHiddenIdentityCategories() {
        GrievanceResponseDTO dto = mapper.toStaffDTO(grievance(true));

        assertThat(dto.isIdentityHidden()).isTrue();
        assertThat(dto.getStudentName()).isNull();
        assertThat(dto.getRegistrationNumber()).isNull();
        assertThat(dto.getMaskedRegistrationNumber()).isEqualTo("Hidden for compliance");
    }

    @Test
    void showsTheStudentForOrdinaryCategories() {
        GrievanceResponseDTO dto = mapper.toStaffDTO(grievance(false));

        assertThat(dto.isIdentityHidden()).isFalse();
        assertThat(dto.getStudentName()).isNotBlank();
        assertThat(dto.getRegistrationNumber()).isEqualTo("REG-1");
    }

    @Test
    void showsPeopleByNameNotEmailAddress() {
        User faculty = User.builder().email("it@college.edu").username("IT Desk").build();
        Grievance grievance = grievance(false);
        grievance.setAssignedTo(faculty);
        StatusHistory change = new StatusHistory();
        change.setActor(faculty);
        grievance.setStatusHistory(List.of(change));

        GrievanceResponseDTO dto = mapper.toStaffDTO(grievance);

        assertThat(dto.getStudentName()).isEqualTo("Asha");
        assertThat(dto.getAssignedToName()).isEqualTo("IT Desk");
        assertThat(dto.getStatusHistory().getFirst().getActorName()).isEqualTo("IT Desk");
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
