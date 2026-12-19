package com.ek.app.autolabel;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface LabelJobRepo extends JpaRepository<LabelJob, Long> {
    Optional<LabelJob> findByIdAndAccountId(Long id, Long accountId);

    Optional<LabelJob> findByAccountIdAndShipmentId(Long accountId, String shipmentId);

    List<LabelJob> findByAccountIdAndStatusIn(Long accountId, Collection<String> statuses);

    List<LabelJob> findTop200ByAccountIdOrderByUpdatedAtDesc(Long accountId);

    @Query("select j from LabelJob j where j.accountId = :acct and j.printRequested = true and j.pdf is not null "
            + "and (j.status = 'LABEL_READY' or (j.status = 'PRINTING' and j.claimedAt < :stale)) order by j.createdAt")
    List<LabelJob> findPrintable(Long acct, Instant stale);

    @Query("select count(j) from LabelJob j where j.accountId = :acct and j.kind = 'SHIPMENT' and j.printedAt >= :since")
    long countPrintedSince(Long acct, Instant since);

    /** Frees the stored label PDF of shipments finished before {@code before}; the row itself stays for the history. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update LabelJob j set j.pdf = null where j.pdf is not null and j.status in ('PRINTED', 'DISPATCHED') and j.updatedAt < :before")
    int clearOldLabels(Instant before);
}
