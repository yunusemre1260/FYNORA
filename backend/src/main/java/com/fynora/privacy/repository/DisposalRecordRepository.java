package com.fynora.privacy.repository;

import com.fynora.privacy.entity.DisposalRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DisposalRecordRepository extends JpaRepository<DisposalRecord, Long> {
}
