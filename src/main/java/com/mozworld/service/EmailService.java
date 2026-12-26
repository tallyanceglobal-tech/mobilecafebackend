package com.mozworld.service;

import com.mozworld.entity.ContactEntity;
import com.mozworld.entity.IssueEntity;

public interface EmailService {
    void sendConfirmation(IssueEntity issue);
    void sendStatusUpdate(IssueEntity issue);
    /** Tells the shop team about a new Contact page message. */
    void sendContactNotification(ContactEntity contact);
}
