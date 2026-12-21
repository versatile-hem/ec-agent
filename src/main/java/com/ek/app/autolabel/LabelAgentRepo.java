package com.ek.app.autolabel;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface LabelAgentRepo extends JpaRepository<LabelAgent, Long> {
    Optional<LabelAgent> findByClientId(String clientId);

    List<LabelAgent> findByAccountIdOrderByCreatedAtDesc(Long accountId);

    Optional<LabelAgent> findByIdAndAccountId(Long id, Long accountId);

    /** Writes only what the heartbeat knows, so a late heartbeat can never undo "revoked". */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update LabelAgent a set a.lastSeenAt = :at, a.hostname = coalesce(:host, a.hostname), a.agentVersion = coalesce(:version, a.agentVersion), "
            + "a.printersJson = coalesce(:printers, a.printersJson) where a.id = :id")
    int recordSeen(Long id, Instant at, String host, String version, String printers);
}
