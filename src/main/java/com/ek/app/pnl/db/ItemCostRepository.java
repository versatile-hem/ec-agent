package com.ek.app.pnl.db;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemCostRepository extends JpaRepository<ItemCost, Long> {
    Optional<ItemCost> findByItemSkuAndEffectiveFrom(String itemSku, java.time.LocalDate effectiveFrom);

    List<ItemCost> findAllByOrderByItemSkuAscEffectiveFromDesc();
}
