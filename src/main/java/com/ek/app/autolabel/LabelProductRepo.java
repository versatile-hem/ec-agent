package com.ek.app.autolabel;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LabelProductRepo extends JpaRepository<LabelProduct, Long> {
    List<LabelProduct> findByAccountIdOrderBySku(Long accountId);

    Optional<LabelProduct> findByAccountIdAndSku(Long accountId, String sku);
}
