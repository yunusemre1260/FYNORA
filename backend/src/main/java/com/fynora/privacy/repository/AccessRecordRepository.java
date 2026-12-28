package com.fynora.privacy.repository;

import com.fynora.privacy.entity.AccessRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccessRecordRepository extends JpaRepository<AccessRecord, Long> {
}
