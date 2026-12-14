package com.ek.app.pnl.db;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PnlChannelLineRepository extends JpaRepository<PnlChannelLine, Long> {
    List<PnlChannelLine> findByMonth(String month);

    @Modifying
    @Query("delete from PnlChannelLine l where l.uploadId = :uploadId")
    int deleteByUploadId(@Param("uploadId") Long uploadId);

    @Query("select distinct l.month from PnlChannelLine l order by l.month")
    List<String> distinctMonths();

    @Query("select l.channel, l.channelSku, max(l.title) from PnlChannelLine l group by l.channel, l.channelSku")
    List<Object[]> distinctChannelSkus();
}
