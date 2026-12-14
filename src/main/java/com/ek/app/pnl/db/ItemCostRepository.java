package com.ek.app.pnl.db;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemCostRepository extends JpaRepository<ItemCost, Long> {

    Optional<ItemCost> findByAccountIdAndItemSkuAndEffectiveFrom(Long accountId, String itemSku, LocalDate effectiveFrom);

    List<ItemCost> findByAccountIdOrderByItemSkuAscEffectiveFromDesc(Long accountId);
}
