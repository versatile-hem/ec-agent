package com.ek.app.analytics.infra.db;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ek.app.analytics.infra.db.AnalyticsReport.ReportStatus;

@Repository
public interface AnalyticsReportRepository extends JpaRepository<AnalyticsReport, UUID> {
    
    Optional<AnalyticsReport> findById(UUID id);
    
    Page<AnalyticsReport> findByStatus(ReportStatus status, Pageable pageable);
    
    Page<AnalyticsReport> findByUploadedByOrderByUploadedAtDesc(String uploadedBy, Pageable pageable);
    
    Page<AnalyticsReport> findAllByOrderByUploadedAtDesc(Pageable pageable);
    
    @Query("SELECT ar FROM AnalyticsReport ar WHERE ar.uploadedAt >= :startDate AND ar.uploadedAt <= :endDate")
    Page<AnalyticsReport> findByUploadDateRange(
        @Param("startDate") java.time.LocalDateTime startDate,
        @Param("endDate") java.time.LocalDateTime endDate,
        Pageable pageable
    );
}
