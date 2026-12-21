package com.ek.app.autolabel;

import java.time.Instant;
import java.util.Collection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface LabelSettingsRepo extends JpaRepository<LabelSettings, Long> {
    Optional<LabelSettings> findByAccountId(Long accountId);

    List<LabelSettings> findByEnabledTrue();

    /** Writes only the "last run" columns, so a seller's edit made while a run was going is never overwritten. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update LabelSettings s set s.lastRunAt = :at, s.lastRunMessage = :msg, s.nextRunAt = :next where s.accountId = :acct")
    int recordRun(Long acct, Instant at, String msg, Instant next);
}
