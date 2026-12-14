package com.ek.app.pnl.db;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelSkuMapRepository extends JpaRepository<ChannelSkuMap, Long> {
    List<ChannelSkuMap> findByChannelOrderByChannelSkuAsc(String channel);

    @Modifying
    @Query("delete from ChannelSkuMap m where m.channel = :channel and m.channelSku = :channelSku")
    int deleteMapping(@Param("channel") String channel, @Param("channelSku") String channelSku);
}
