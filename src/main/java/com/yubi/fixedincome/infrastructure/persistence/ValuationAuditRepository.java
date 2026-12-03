package com.yubi.fixedincome.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ValuationAuditRepository extends JpaRepository<ValuationAuditEntity, Long> {

    List<ValuationAuditEntity> findByBondIdOrderByEvaluatedAtDesc(String bondId);
}
