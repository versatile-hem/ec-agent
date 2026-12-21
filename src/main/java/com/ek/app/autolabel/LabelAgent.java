package com.ek.app.autolabel;

import java.time.Instant;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A print app installed on a seller's computer. It signs in with its own client id and secret, which can be revoked. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "label_agent", uniqueConstraints = @UniqueConstraint(name = "uq_label_agent_client", columnNames = "client_id"))
public class LabelAgent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Column(name = "client_id", nullable = false, length = 40)
    private String clientId;
    /** SHA-256 of the secret. The secret itself is shown once and never stored. */
    @Column(name = "secret_hash", nullable = false, length = 64)
    private String secretHash;
    @Column(length = 120)
    private String name;
    @Column(length = 120)
    private String hostname;
    @Column(name = "agent_version", length = 40)
    private String agentVersion;
    @Column(name = "printers_json", length = 4000)
    private String printersJson;
    @Column(name = "last_seen_at")
    private Instant lastSeenAt;
    @Column(nullable = false)
    private boolean revoked;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
