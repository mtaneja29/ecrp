package io.github.mtaneja29.ecrp.dto;

import java.time.Instant;

import io.github.mtaneja29.ecrp.entity.ActionHistory;
import io.github.mtaneja29.ecrp.entity.ActionStatus;

/** Who changed a customer's status, and when. */
public record HistoryEntry(
        ActionStatus action,
        String username,
        Instant createdAt) {

    public static HistoryEntry from(ActionHistory entry) {
        return new HistoryEntry(entry.getAction(), entry.getUsername(), entry.getCreatedAt());
    }
}
