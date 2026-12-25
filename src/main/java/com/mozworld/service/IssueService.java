package com.mozworld.service;

import java.util.List;

import com.mozworld.entity.IssueEntity;

public interface IssueService {
    IssueEntity createIssue(IssueEntity issue);
    IssueEntity getIssueByTrackingId(String trackingId);

    // Portal: full list, newest first
    List<IssueEntity> getAllIssues();

    // Portal: updates status, keeps progress in sync, notifies the customer
    IssueEntity updateStatus(Long id, String status);

    // Customer feedback after completion
    IssueEntity submitFeedback(String trackingId, int rating, String comment);
    List<IssueEntity> getTestimonials();
    IssueEntity setFeedbackPublished(Long id, boolean published);
}
