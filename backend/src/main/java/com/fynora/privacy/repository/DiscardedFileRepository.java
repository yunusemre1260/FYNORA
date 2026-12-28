package com.fynora.privacy.repository;

import com.fynora.privacy.entity.DiscardedFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscardedFileRepository extends JpaRepository<DiscardedFile, Long> {
}
