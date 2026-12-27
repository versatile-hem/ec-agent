package com.ek.app.pnl.db;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemCostRepository extends JpaRepository<ItemCost, Long> {

    Optional<ItemCost> findByAccountIdAndItemSkuAndEffectiveFrom(Long accountId, String itemSku, LocalDate effectiveFrom);

    List<ItemCost> findByAccountIdOrderByItemSkuAscEffectiveFromDesc(Long accountId);

    @Modifying
    @Query("delete from ItemCost c where c.accountId = :accountId and c.itemSku = :itemSku")
    int deleteProduct(@Param("accountId") Long accountId, @Param("itemSku") String itemSku);
}
