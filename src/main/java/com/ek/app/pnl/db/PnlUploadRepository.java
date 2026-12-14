package com.ek.app.pnl.db;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PnlUploadRepository extends JpaRepository<PnlUpload, Long> {

    Optional<PnlUpload> findByAccountIdAndChannelAndReportTypeAndMonth(Long accountId, String channel, String reportType, String month);

    List<PnlUpload> findByAccountIdAndMonthOrderByChannelAscReportTypeAsc(Long accountId, String month);
}
