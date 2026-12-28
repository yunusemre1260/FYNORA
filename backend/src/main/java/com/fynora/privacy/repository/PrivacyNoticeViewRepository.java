package com.fynora.privacy.repository;

import com.fynora.privacy.entity.PrivacyNoticeView;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrivacyNoticeViewRepository extends JpaRepository<PrivacyNoticeView, Long> {

    Optional<PrivacyNoticeView> findTopByUserIdOrderByIdDesc(Long userId);

    List<PrivacyNoticeView> findByUserIdOrderByIdAsc(Long userId);
}
