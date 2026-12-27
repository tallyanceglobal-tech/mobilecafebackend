package com.mozworld.service;

import java.util.List;

import com.mozworld.entity.IssueEntity;

/**
 * Keeps a Google Sheet in step with the repair requests: one row per tracking ID,
 * added when a request is created and updated on every status change or review.
 */
public interface SheetSyncService {

    boolean isConfigured();

    /** Queues the request's row to be added or updated in the background. */
    void upsertAsync(IssueEntity issue);

    /** Sends every request now and returns how many rows the sheet confirmed. */
    int syncAll(List<IssueEntity> issues) throws Exception;
}
