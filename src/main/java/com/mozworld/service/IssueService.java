package com.mozworld.service;

import com.mozworld.entity.IssueEntity;
import java.util.List;

public interface IssueService {
    IssueEntity createIssue(IssueEntity issue);
    IssueEntity getIssueByTrackingId(String trackingId);

    // Portal — full list for the table, newest first
    List<IssueEntity> getAllIssues();

    // Portal — updates status and automatically keeps progress % in sync
    IssueEntity updateStatus(Long id, String status);
}