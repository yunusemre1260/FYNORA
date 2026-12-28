package com.fynora.privacy.service;

import com.fynora.common.exception.ApiException;
import com.fynora.notification.service.NotificationService;
import com.fynora.privacy.dto.PrivacyDtos;
import com.fynora.privacy.dto.PrivacyDtos.AdminRequestResponse;
import com.fynora.privacy.dto.PrivacyDtos.PrivacyOverview;
import com.fynora.privacy.dto.PrivacyDtos.RequestResponse;
import com.fynora.privacy.entity.PrivacyNoticeView;
import com.fynora.privacy.entity.PrivacyRequest;
import com.fynora.privacy.entity.PrivacyRequest.RequestStatus;
import com.fynora.privacy.entity.PrivacyRequest.RequestType;
import com.fynora.privacy.repository.PrivacyNoticeViewRepository;
import com.fynora.privacy.repository.PrivacyRequestRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.time.Instant;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Aydınlatma metni kayıtları ve KVKK m. 11 başvuruları. */
@Service
public class PrivacyService {

    static final int MAX_OPEN_REQUESTS = 5;

    private final CurrentUserService currentUserService;
    private final PrivacyNoticeViewRepository noticeRepository;
    private final PrivacyRequestRepository requestRepository;
    private final NotificationService notificationService;

    public PrivacyService(CurrentUserService currentUserService, PrivacyNoticeViewRepository noticeRepository,
                          PrivacyRequestRepository requestRepository, NotificationService notificationService) {
        this.currentUserService = currentUserService;
        this.noticeRepository = noticeRepository;
        this.requestRepository = requestRepository;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public PrivacyOverview overview() {
        Long userId = currentUserService.requireCurrentUser().getId();
        PrivacyNoticeView latest = noticeRepository.findTopByUserIdOrderByIdDesc(userId).orElse(null);
        return new PrivacyOverview(latest == null ? null : latest.getVersion(),
                latest == null ? null : latest.getShownAt(),
                requestRepository.findByUserIdOrderByIdDesc(userId).stream().map(RequestResponse::of).toList());
    }

    @Transactional
    public void noticeShown(String version) {
        recordNotice(currentUserService.requireCurrentUser().getId(), version);
    }

    /** Kayıt ekranında gösterilen metin, hesapla aynı transaction'da kaydedilir. */
    @EventListener
    @Transactional
    public void onNoticeShown(PrivacyNoticeShownEvent event) {
        recordNotice(event.userId(), event.version());
    }

    private void recordNotice(Long userId, String version) {
        if (version == null || !version.matches(PrivacyDtos.VERSION_PATTERN)) {
            return;
        }
        boolean known = noticeRepository.findTopByUserIdOrderByIdDesc(userId)
                .filter(view -> view.getVersion().equals(version)).isPresent();
        if (!known) {
            noticeRepository.save(new PrivacyNoticeView(userId, version, Instant.now()));
        }
    }

    @Transactional
    public RequestResponse createRequest(RequestType type, String message) {
        User user = currentUserService.requireCurrentUser();
        if (requestRepository.countByUserIdAndStatus(user.getId(), RequestStatus.OPEN) >= MAX_OPEN_REQUESTS) {
            throw ApiException.conflict("Yanıt bekleyen " + MAX_OPEN_REQUESTS
                    + " başvurunuz var. Yanıtlandıktan sonra yenisini açabilirsiniz.");
        }
        PrivacyRequest saved = requestRepository.saveAndFlush(
                new PrivacyRequest(user, type, message.trim(), Instant.now()));
        notificationService.notifyPrivacyRequestCreated(saved.getId());
        return RequestResponse.of(saved);
    }

    // --- SUPER_ADMIN ---

    @Transactional(readOnly = true)
    public List<AdminRequestResponse> listForAdmin(boolean open) {
        requireSuperAdmin();
        List<PrivacyRequest> requests = open
                ? requestRepository.findByStatusOrderByDueAtAsc(RequestStatus.OPEN)
                : requestRepository.findTop100ByStatusNotOrderByAnsweredAtDesc(RequestStatus.OPEN);
        return requests.stream().map(AdminRequestResponse::of).toList();
    }

    @Transactional
    public AdminRequestResponse answer(Long id, boolean accepted, String answer) {
        User admin = requireSuperAdmin();
        PrivacyRequest request = requestRepository.findForUpdateById(id)
                .orElseThrow(() -> ApiException.notFound("Başvuru bulunamadı."));
        if (request.getStatus() != RequestStatus.OPEN) {
            throw ApiException.conflict("Bu başvuru zaten sonuçlandırılmış.");
        }
        request.close(accepted ? RequestStatus.ACCEPTED : RequestStatus.REJECTED, answer.trim(), admin.getId(),
                Instant.now());
        notificationService.notifyPrivacyRequestAnswered(request.getUser(), id);
        return AdminRequestResponse.of(request);
    }

    private User requireSuperAdmin() {
        User user = currentUserService.requireCurrentUser();
        if (!CurrentUserService.isSuperAdmin(user)) {
            throw ApiException.forbidden("KVKK başvurularını yalnızca süper yönetici görebilir.");
        }
        return user;
    }
}
