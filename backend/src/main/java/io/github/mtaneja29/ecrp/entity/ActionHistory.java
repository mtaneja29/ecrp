package io.github.mtaneja29.ecrp.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One change of a customer's status. Rows are only added, never changed, so there are no setters. */
@Entity
@Table(name = "action_history")
public class ActionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long customerId;

    @Enumerated(EnumType.STRING)
    private ActionStatus action;

    private String username;

    private Instant createdAt;

    // JPA needs a constructor without arguments
    protected ActionHistory() {
    }

    public ActionHistory(Long customerId, ActionStatus action, String username, Instant createdAt) {
        this.customerId = customerId;
        this.action = action;
        this.username = username;
        this.createdAt = createdAt;
    }

    public ActionStatus getAction() {
        return action;
    }

    public String getUsername() {
        return username;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
