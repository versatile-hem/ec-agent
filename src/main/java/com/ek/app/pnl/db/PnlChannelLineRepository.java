package com.ek.app.pnl.db;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PnlChannelLineRepository extends JpaRepository<PnlChannelLine, Long> {

    List<PnlChannelLine> findByAccountId(Long accountId);

    List<PnlChannelLine> findByAccountIdAndMonth(Long accountId, String month);

    @Modifying
    @Query("delete from PnlChannelLine l where l.accountId = :accountId and l.uploadId = :uploadId")
    int deleteByUploadId(@Param("accountId") Long accountId, @Param("uploadId") Long uploadId);

    @Query("select distinct l.month from PnlChannelLine l where l.accountId = :accountId order by l.month")
    List<String> distinctMonths(@Param("accountId") Long accountId);
}
