package com.ek.app.pnl.db;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PnlUploadRepository extends JpaRepository<PnlUpload, Long> {

    Optional<PnlUpload> findByAccountIdAndChannelAndReportTypeAndMonth(Long accountId, String channel, String reportType, String month);

    List<PnlUpload> findByAccountIdAndMonthOrderByChannelAscReportTypeAsc(Long accountId, String month);

    /** Months this account has uploaded something for, newest first. */
    @org.springframework.data.jpa.repository.Query("select distinct u.month from PnlUpload u where u.accountId = :accountId order by u.month desc")
    List<String> findMonths(@org.springframework.data.repository.query.Param("accountId") Long accountId);
}
