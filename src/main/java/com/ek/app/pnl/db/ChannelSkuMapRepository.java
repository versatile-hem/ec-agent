package com.ek.app.pnl.db;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelSkuMapRepository extends JpaRepository<ChannelSkuMap, Long> {

    List<ChannelSkuMap> findByAccountId(Long accountId);

    List<ChannelSkuMap> findByAccountIdAndChannelOrderByChannelSkuAsc(Long accountId, String channel);

    @Modifying
    @Query("delete from ChannelSkuMap m where m.accountId = :accountId and m.channel = :channel and m.channelSku = :channelSku")
    int deleteMapping(@Param("accountId") Long accountId, @Param("channel") String channel, @Param("channelSku") String channelSku);

    List<ChannelSkuMap> findByAccountIdAndItemSku(Long accountId, String itemSku);

    @Modifying
    @Query("delete from ChannelSkuMap m where m.accountId = :accountId and m.itemSku = :itemSku")
    int deleteByItem(@Param("accountId") Long accountId, @Param("itemSku") String itemSku);
}
