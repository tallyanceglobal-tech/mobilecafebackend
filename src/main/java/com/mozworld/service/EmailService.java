package com.mozworld.service;

import com.mozworld.entity.IssueEntity;

public interface EmailService {
    void sendConfirmation(IssueEntity issue);
    void sendStatusUpdate(IssueEntity issue);
}
