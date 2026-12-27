package com.mozworld.serviceimpl;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.mozworld.entity.IssueEntity;
import com.mozworld.repo.IssueRepository;
import com.mozworld.service.EmailService;
import com.mozworld.service.IssueService;
import com.mozworld.service.SheetSyncService;
import com.mozworld.service.WhatsAppService;

@Service
public class IssueServiceImpl implements IssueService {

    private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private WhatsAppService whatsAppService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private SheetSyncService sheetSync;

    @Value("${app.brand.name}")
    private String brandName;

    @Override
    public IssueEntity createIssue(IssueEntity issue) {
        issue.setTrackingId(generateTrackingId());
        LocalDateTime now = LocalDateTime.now();
        issue.setCreatedDate(now);
        issue.setUpdatedDate(now);
        issue.setCompletedDate(null);
        IssueEntity saved = issueRepository.save(issue);
        whatsAppService.sendIssueNotification(saved);
        emailService.sendConfirmation(saved);
        sheetSync.upsertAsync(saved);
        return saved;
    }

    private String generateTrackingId() {
        String id;
        do {
            StringBuilder sb = new StringBuilder("AZM-");
            for (int i = 0; i < 8; i++) sb.append(ID_CHARS.charAt(RANDOM.nextInt(ID_CHARS.length())));
            id = sb.toString();
        } while (issueRepository.findByTrackingId(id).isPresent());
        return id;
    }

    @Override
    public IssueEntity getIssueByTrackingId(String trackingId) {
        return issueRepository.findByTrackingId(trackingId)
                .orElseThrow(() -> new RuntimeException("Issue not found"));
    }

    @Override
    public List<IssueEntity> getAllIssues() {
        return issueRepository.findAllByOrderByCreatedDateDesc();
    }

    @Override
    public IssueEntity updateStatus(Long id, String status) {
        IssueEntity issue = issueRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Issue not found"));

        boolean changed = !status.equals(issue.getStatus());
        issue.setStatus(status);
        issue.setProgress(progressForStatus(status));
        if (changed) {
            LocalDateTime now = LocalDateTime.now();
            issue.setUpdatedDate(now);
            issue.setCompletedDate("Completed".equals(status) ? now : null);
        }
        IssueEntity saved = issueRepository.save(issue);

        if (changed) {
            whatsAppService.sendStatusUpdate(saved, messageForStatus(status));
            emailService.sendStatusUpdate(saved);
            sheetSync.upsertAsync(saved);
        }
        return saved;
    }

    @Override
    public IssueEntity submitFeedback(String trackingId, int rating, String comment) {
        IssueEntity issue = getIssueByTrackingId(trackingId);
        if (!"Completed".equals(issue.getStatus())) throw new IllegalStateException("not-completed");
        if (issue.getRating() != null) throw new IllegalStateException("already-rated");
        issue.setRating(rating);
        issue.setFeedback(comment == null || comment.isBlank() ? null : comment.trim());
        issue.setFeedbackDate(LocalDateTime.now());
        issue.setFeedbackPublished(Boolean.TRUE);
        IssueEntity saved = issueRepository.save(issue);
        sheetSync.upsertAsync(saved);
        return saved;
    }

    @Override
    public List<IssueEntity> getTestimonials() {
        return issueRepository.findTop12ByRatingIsNotNullAndFeedbackPublishedTrueOrderByFeedbackDateDesc();
    }

    @Override
    public IssueEntity setFeedbackPublished(Long id, boolean published) {
        IssueEntity issue = issueRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Issue not found"));
        issue.setFeedbackPublished(published);
        return issueRepository.save(issue);
    }

    private int progressForStatus(String status) {
        if (status == null) return 0;
        switch (status) {
            case "In Progress": return 40;
            case "In Journey": return 75;
            case "Completed": return 100;
            default: return 0;
        }
    }

    private String messageForStatus(String status) {
        switch (status) {
            case "In Progress": return "Our technician has started working on your device.";
            case "In Journey": return "Your repair is done and going through final checks.";
            case "Completed": return "Your device is repaired and ready. Thank you for choosing " + brandName + "!";
            default: return "Your request has been received and is waiting for a technician.";
        }
    }
}
