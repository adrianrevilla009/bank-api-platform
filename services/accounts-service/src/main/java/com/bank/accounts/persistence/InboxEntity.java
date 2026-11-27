package com.bank.accounts.persistence;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "inbox")
public class InboxEntity {
    @Id
    @Column(name = "event_id")
    private String eventId;
    @Column(name = "processed_at", nullable = false)
    private OffsetDateTime processedAt = OffsetDateTime.now();

    protected InboxEntity() {
    }

    public InboxEntity(String eventId) {
        this.eventId = eventId;
    }

    public String getEventId() { return eventId; }
}
