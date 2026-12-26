package com.college.icrs.service;

import com.college.icrs.exception.ResourceNotFoundException;
import com.college.icrs.logging.IcrsLog;
import com.college.icrs.dto.CommentResponseDTO;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Priority;
import com.college.icrs.model.Sentiment;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import com.college.icrs.rag.EmbeddingService;
import com.college.icrs.repository.GrievanceRepository;
import com.college.icrs.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
@lombok.RequiredArgsConstructor
@Slf4j
public class GrievanceService {

    private final GrievanceRepository grievanceRepository;
    private final UserRepository userRepository;
    private final EmbeddingService embeddingService;
    private final GrievanceStatusAuditService grievanceStatusAuditService;
    private final GrievanceNotificationService grievanceNotificationService;
    private final GrievanceCommentService grievanceCommentService;

    public Grievance createGrievance(Grievance grievance, Long studentId) {
        log.info(IcrsLog.event("grievance.create.start", "studentId", studentId, "title", grievance.getTitle()));
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found with id: " + studentId));

        grievance.setStudent(student);
        prepareNewGrievance(grievance);

        Grievance saved = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(saved);
        log.info(IcrsLog.event("grievance.create.completed",
                "grievanceId", saved.getId(),
                "status", saved.getStatus(),
                "assignedTo", saved.getAssignedTo() != null ? saved.getAssignedTo().getEmail() : null));
        grievanceNotificationService.sendSubmissionEmail(student, saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public Grievance getGrievanceById(Long id) {
        return grievanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Grievance not found with id: " + id));
    }

    public void routeConfidentialGrievanceToStaff(long id) {
        grievanceRepository.findByIdForUpdate(id)
                .filter(grievance -> grievance.confidential() && grievance.getAiDecisionAt() == null
                        && (grievance.getStatus() == Status.SUBMITTED || grievance.getStatus() == Status.IN_PROGRESS))
                .ifPresent(this::prepareConfidentialStaffReview);
    }

    public Grievance updateGrievance(Long id, Grievance grievanceDetails) {
        Grievance grievance = getGrievanceById(id);
        Status fromStatus = grievance.getStatus();
        Status targetStatus = fromStatus;

        applyGrievanceDetails(grievance, grievanceDetails);
        if (grievance.confidential() && grievance.getAiDecisionAt() == null) {
            prepareConfidentialStaffReview(grievance);
            targetStatus = grievance.getStatus();
        }
        if (grievanceDetails.getStatus() != null) {
            targetStatus = grievanceDetails.getStatus();
            reconcileAiFlagsForManualStatusChange(grievance, targetStatus);
            grievance.setStatus(targetStatus);
        }

        Grievance saved = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(saved);
        grievanceStatusAuditService.appendStatusHistory(saved, fromStatus, targetStatus, null);
        if (fromStatus != targetStatus) {
            grievanceNotificationService.sendStatusChangeEmail(grievance.getStudent(), saved, fromStatus, targetStatus);
        }
        return saved;
    }

    public void deleteGrievance(Long id) {
        Grievance grievance = getGrievanceById(id);
        embeddingService.removeGrievance(grievance.getId());
        grievanceRepository.delete(grievance);
    }

    @Transactional(readOnly = true)
    public Page<Grievance> getAllGrievances(Pageable pageable) {
        return grievanceRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public List<Grievance> getGrievancesByStudent(Long studentId) {
        return grievanceRepository.findByStudentIdOrderByCreatedAtDesc(studentId);
    }

    @Transactional(readOnly = true)
    public Page<Grievance> getGrievancesByStatus(Status status, Pageable pageable) {
        return grievanceRepository.findByStatus(status, pageable);
    }

    public Grievance assignGrievanceToFaculty(Long grievanceId, Long facultyId) {
        Grievance grievance = getGrievanceById(grievanceId);
        User faculty = userRepository.findById(facultyId)
                .orElseThrow(() -> new ResourceNotFoundException("Faculty not found with id: " + facultyId));

        reconcileAiFlagsForManualStatusChange(grievance, Status.IN_PROGRESS);
        grievance.setAssignedTo(faculty);
        grievance.setStatus(Status.IN_PROGRESS);
        Grievance updated = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(updated);
        grievanceNotificationService.sendAssignmentEmail(grievance.getStudent(), faculty, updated);
        return updated;
    }

    public Grievance updateGrievanceStatus(Long grievanceId, Status status) {
        log.info(IcrsLog.event("grievance.status.update.start", "grievanceId", grievanceId, "targetStatus", status));
        Grievance grievance = getGrievanceById(grievanceId);
        Status fromStatus = grievance.getStatus();
        reconcileAiFlagsForManualStatusChange(grievance, status);
        grievance.setStatus(status);
        Grievance saved = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(saved);
        grievanceStatusAuditService.appendStatusHistory(saved, fromStatus, status, null);

        grievanceNotificationService.sendStatusChangeEmail(grievance.getStudent(), saved, fromStatus, status);
        log.info(IcrsLog.event("grievance.status.update.completed",
                "grievanceId", grievanceId,
                "fromStatus", fromStatus,
                "toStatus", status));
        return saved;
    }

    public Grievance applyAiDecisionMetadata(
            Long grievanceId,
            Priority priority,
            Sentiment sentiment,
            String aiTitle,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource,
            LocalDateTime aiDecisionAt
    ) {
        log.info(IcrsLog.event("grievance.ai.metadata.update.start", "grievanceId", grievanceId));
        Grievance grievance = getGrievanceById(grievanceId);
        applyAiMetadata(grievance, priority, sentiment, aiTitle, aiConfidence, aiModelName, aiDecisionSource, aiDecisionAt);
        Grievance saved = grievanceRepository.save(grievance);
        log.info(IcrsLog.event("grievance.ai.metadata.update.completed",
                "grievanceId", grievanceId,
                "priority", priority,
                "sentiment", sentiment,
                "confidence", aiConfidence));
        return saved;
    }

    public Grievance updateAiRecommendation(
            Long grievanceId,
            String aiResolutionText,
            String aiResolutionComment,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource,
            LocalDateTime aiDecisionAt
    ) {
        log.info(IcrsLog.event("grievance.ai.manual-review.start", "grievanceId", grievanceId));
        Grievance grievance = getGrievanceById(grievanceId);
        Status currentStatus = grievance.getStatus();
        applyAiRecommendation(grievance, aiResolutionText, aiResolutionComment, aiConfidence, aiModelName, aiDecisionSource, aiDecisionAt);
        Grievance saved = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(saved);
        grievanceStatusAuditService.appendStatusHistory(saved, currentStatus, currentStatus, "Redirected to the corresponding faculty by AI");
        log.info(IcrsLog.event("grievance.ai.manual-review.completed",
                "grievanceId", grievanceId,
                "status", saved.getStatus(),
                "confidence", grievance.getAiConfidence()));
        return saved;
    }

    public Grievance markResolvedByAi(
            Long grievanceId,
            String aiResolutionText,
            String aiResolutionComment,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource
    ) {
        log.info(IcrsLog.event("grievance.ai.resolve.start", "grievanceId", grievanceId));
        Grievance grievance = getGrievanceById(grievanceId);
        Status fromStatus = grievance.getStatus();

        applyResolvedByAi(grievance, aiResolutionText, aiResolutionComment, aiConfidence, aiModelName, aiDecisionSource);

        Grievance saved = grievanceRepository.save(grievance);
        embeddingService.indexGrievance(saved);
        grievanceStatusAuditService.appendStatusHistory(saved, fromStatus, Status.RESOLVED, "Resolved by AI");
        grievanceNotificationService.sendStatusChangeEmail(grievance.getStudent(), saved, fromStatus, Status.RESOLVED);
        log.info(IcrsLog.event("grievance.ai.resolve.completed",
                "grievanceId", grievanceId,
                "fromStatus", fromStatus,
                "toStatus", saved.getStatus(),
                "confidence", aiConfidence));
        return saved;
    }

    public CommentResponseDTO addSystemComment(
            Long grievanceId,
            String systemAuthorEmail,
            String body
    ) {
        Grievance grievance = getGrievanceById(grievanceId);
        return grievanceCommentService.addSystemComment(grievance, systemAuthorEmail, body);
    }

    public CommentResponseDTO addComment(Long grievanceId, String authorEmail, String body) {
        Grievance grievance = getGrievanceById(grievanceId);
        return grievanceCommentService.addComment(grievance, authorEmail, body);
    }

    @Transactional(readOnly = true)
    public List<CommentResponseDTO> getComments(Long grievanceId, String requesterEmail) {
        Grievance grievance = getGrievanceById(grievanceId);
        return grievanceCommentService.getComments(grievance, requesterEmail);
    }

    @Transactional(readOnly = true)
    public Map<String, Long> getGrievanceStatistics() {
        Map<String, Long> stats = new HashMap<>();
        long resolvedCount = grievanceRepository.countByStatus(Status.RESOLVED);
        long aiResolvedCount = grievanceRepository.countByAiResolvedTrue();
        stats.put("total", grievanceRepository.count());
        stats.put("submitted", grievanceRepository.countByStatus(Status.SUBMITTED));
        stats.put("inProgress", grievanceRepository.countByStatus(Status.IN_PROGRESS));
        stats.put("resolved", resolvedCount);
        stats.put("aiResolved", aiResolvedCount);
        stats.put("humanResolved", Math.max(resolvedCount - aiResolvedCount, 0));
        return stats;
    }

    private void initializeAiFieldsForNewGrievance(Grievance grievance) {
        grievance.setPriority(null);
        grievance.setSentiment(null);
        grievance.setAiResolved(false);
        grievance.setAiConfidence(null);
        grievance.setAiTitle(null);
        grievance.setAiResolutionText(null);
        grievance.setAiResolutionComment(null);
        grievance.setAiModelName(null);
        grievance.setAiDecisionAt(null);
        grievance.setAiDecisionSource(null);
    }

    private void reconcileAiFlagsForManualStatusChange(Grievance grievance, Status targetStatus) {
        if (targetStatus != Status.RESOLVED) {
            grievance.setAiResolved(false);
        }
    }

    private void prepareNewGrievance(Grievance grievance) {
        grievance.setStatus(Status.SUBMITTED);
        initializeAiFieldsForNewGrievance(grievance);
        if (grievance.confidential()) {
            prepareConfidentialStaffReview(grievance);
        } else {
            applyDefaultAssignee(grievance);
        }
    }

    private void prepareConfidentialStaffReview(Grievance grievance) {
        grievance.setPriority(Priority.HIGH);
        grievance.setAiDecisionSource(Grievance.CONFIDENTIAL_STAFF_ROUTING);
        if (grievance.getStatus() == Status.SUBMITTED || grievance.getStatus() == Status.IN_PROGRESS) {
            applyDefaultAssignee(grievance);
        }
    }

    private void applyDefaultAssignee(Grievance grievance) {
        if (grievance.getAssignedTo() == null && grievance.getSubcategory() != null && grievance.getSubcategory().getDefaultAssignee() != null) {
            grievance.setAssignedTo(grievance.getSubcategory().getDefaultAssignee());
            grievance.setStatus(Status.IN_PROGRESS);
            return;
        }
        if (grievance.getAssignedTo() == null && grievance.getCategory() != null && grievance.getCategory().getDefaultAssignee() != null) {
            grievance.setAssignedTo(grievance.getCategory().getDefaultAssignee());
            grievance.setStatus(Status.IN_PROGRESS);
        }
    }

    private void applyGrievanceDetails(Grievance grievance, Grievance grievanceDetails) {
        grievance.setTitle(grievanceDetails.getTitle());
        grievance.setDescription(grievanceDetails.getDescription());
        if (grievanceDetails.getCategory() != null) {
            grievance.setCategory(grievanceDetails.getCategory());
            grievance.setSubcategory(grievanceDetails.getSubcategory());
        }
    }

    private void applyAiMetadata(
            Grievance grievance,
            Priority priority,
            Sentiment sentiment,
            String aiTitle,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource,
            LocalDateTime aiDecisionAt
    ) {
        grievance.setPriority(priority);
        grievance.setSentiment(sentiment);
        grievance.setAiTitle(aiTitle);
        grievance.setAiConfidence(aiConfidence);
        grievance.setAiModelName(aiModelName);
        grievance.setAiDecisionSource(aiDecisionSource);
        grievance.setAiDecisionAt(aiDecisionAt != null ? aiDecisionAt : LocalDateTime.now());
        grievance.setAiResolved(false);
    }

    private void applyAiRecommendation(
            Grievance grievance,
            String aiResolutionText,
            String aiResolutionComment,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource,
            LocalDateTime aiDecisionAt
    ) {
        grievance.setAiResolved(false);
        grievance.setAiResolutionText(aiResolutionText);
        grievance.setAiResolutionComment(aiResolutionComment);
        if (aiConfidence != null) {
            grievance.setAiConfidence(aiConfidence);
        }
        grievance.setAiModelName(aiModelName);
        grievance.setAiDecisionSource(aiDecisionSource);
        grievance.setAiDecisionAt(aiDecisionAt != null ? aiDecisionAt : LocalDateTime.now());
    }

    private void applyResolvedByAi(
            Grievance grievance,
            String aiResolutionText,
            String aiResolutionComment,
            Double aiConfidence,
            String aiModelName,
            String aiDecisionSource
    ) {
        grievance.setAiResolved(true);
        grievance.setAiResolutionText(aiResolutionText);
        grievance.setAiResolutionComment(aiResolutionComment);
        grievance.setAiConfidence(aiConfidence);
        grievance.setAiModelName(aiModelName);
        grievance.setAiDecisionSource(aiDecisionSource);
        grievance.setAiDecisionAt(LocalDateTime.now());
        grievance.setStatus(Status.RESOLVED);
    }
}
