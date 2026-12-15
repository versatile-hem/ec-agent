package com.ek.app.account;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanEnquiryRepository extends JpaRepository<PlanEnquiry, Long> {
    List<PlanEnquiry> findAllByOrderByCreatedAtDesc();

    long countByAccountIdAndCreatedAtAfter(Long accountId, Instant since);
}
