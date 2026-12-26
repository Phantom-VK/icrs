package com.college.icrs.utils;

import com.college.icrs.dto.GrievanceRequestDTO;
import com.college.icrs.dto.GrievanceResponseDTO;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.StatusHistory;
import com.college.icrs.model.User;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class GrievanceMapper {

    public Grievance toEntity(GrievanceRequestDTO dto) {
        if (dto == null) {
            return null;
        }

        Grievance grievance = new Grievance();
        grievance.setTitle(dto.getTitle());
        grievance.setDescription(dto.getDescription());
        grievance.setRegistrationNumber(dto.getRegistrationNumber());
        return grievance;
    }

    /** View for faculty and admins: the student is masked where the category requires it. */
    public GrievanceResponseDTO toStaffDTO(Grievance grievance) {
        return toDTO(grievance, grievance != null && grievance.hidesStudentIdentity());
    }

    /** View for the student who filed the grievance: no internal operator notes. */
    public GrievanceResponseDTO toStudentDTO(Grievance grievance) {
        GrievanceResponseDTO dto = toDTO(grievance, false);
        if (dto != null) {
            dto.setAiResolutionComment(null);
        }
        return dto;
    }

    private GrievanceResponseDTO toDTO(Grievance grievance, boolean hideIdentity) {
        if (grievance == null) {
            return null;
        }

        GrievanceResponseDTO dto = new GrievanceResponseDTO();
        dto.setId(grievance.getId());
        dto.setTitle(grievance.getTitle());
        dto.setDescription(grievance.getDescription());
        if (grievance.getCategory() != null) {
            dto.setCategoryId(grievance.getCategory().getId());
            dto.setCategoryName(grievance.getCategory().getName());
            dto.setCategory(grievance.getCategory().getName());
            dto.setSensitiveCategory(Boolean.TRUE.equals(grievance.getCategory().getSensitive()));
        }
        if (grievance.getSubcategory() != null) {
            dto.setSubcategoryId(grievance.getSubcategory().getId());
            dto.setSubcategoryName(grievance.getSubcategory().getName());
            dto.setSubcategory(grievance.getSubcategory().getName());
        }
        dto.setStatus(grievance.getStatus());
        dto.setPriority(grievance.getPriority());
        dto.setSentiment(grievance.getSentiment());
        dto.setAiResolved(grievance.isAiResolved());
        dto.setAiConfidence(grievance.getAiConfidence());
        dto.setAiTitle(grievance.getAiTitle());
        dto.setAiResolutionText(grievance.getAiResolutionText());
        dto.setAiResolutionComment(grievance.getAiResolutionComment());
        dto.setAiModelName(grievance.getAiModelName());
        dto.setAiDecisionAt(grievance.getAiDecisionAt());
        dto.setAiDecisionSource(grievance.getAiDecisionSource());
        dto.setIdentityHidden(hideIdentity);

        if (hideIdentity) {
            dto.setRegistrationNumber(null);
            dto.setMaskedRegistrationNumber("Hidden for compliance");
        } else {
            dto.setRegistrationNumber(grievance.getRegistrationNumber());
            dto.setMaskedRegistrationNumber(grievance.getRegistrationNumber());
        }
        // Map user names
        if (grievance.getStudent() != null && !hideIdentity) {
            dto.setStudentName(grievance.getStudent().getDisplayName());
        }
        if (grievance.getAssignedTo() != null) {
            dto.setAssignedToName(grievance.getAssignedTo().getDisplayName());
        }

        dto.setCreatedAt(grievance.getCreatedAt());
        dto.setUpdatedAt(grievance.getUpdatedAt());
        if (grievance.getStatusHistory() != null) {
            List<GrievanceResponseDTO.StatusHistoryItem> history = grievance.getStatusHistory().stream()
                    .map(entry -> mapStatusHistory(entry, hideIdentity ? grievance.getStudent() : null))
                    .toList();
            dto.setStatusHistory(history);
        }

        return dto;
    }

    public List<GrievanceResponseDTO> toStudentDTOList(List<Grievance> grievances) {
        return grievances.stream()
                .map(this::toStudentDTO)
                .toList();
    }

    public void updateEntityFromDTO(GrievanceRequestDTO dto, Grievance grievance) {
        if (dto == null || grievance == null) {
            return;
        }

        grievance.setTitle(dto.getTitle());
        grievance.setDescription(dto.getDescription());
    }

    private GrievanceResponseDTO.StatusHistoryItem mapStatusHistory(StatusHistory history, User hiddenStudent) {
        GrievanceResponseDTO.StatusHistoryItem item = new GrievanceResponseDTO.StatusHistoryItem();
        item.setFromStatus(history.getFromStatus() != null ? history.getFromStatus().name() : null);
        item.setToStatus(history.getToStatus() != null ? history.getToStatus().name() : null);
        item.setChangedAt(history.getChangedAt());
        if (history.getActor() != null && !history.getActor().equals(hiddenStudent)) {
            item.setActorName(history.getActor().getDisplayName());
        }
        item.setReason(history.getReason());
        return item;
    }
}
