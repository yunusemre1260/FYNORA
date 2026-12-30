package com.fynora.notification.service;

import com.fynora.report.entity.ItemReport.HandoverMode;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.common.exception.ApiException;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.Institution.InstitutionStatus;
import com.fynora.institution.entity.InstitutionMembership.InstitutionRole;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.dto.ReadAllResponse;
import com.fynora.notification.dto.UnreadCountResponse;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.mail.NotificationMailEvent;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import com.fynora.user.entity.User.UserStatus;
import com.fynora.user.repository.UserRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Merkezi uygulama içi bildirim servisi.
 *
 * <ul>
 *   <li>Tüm bildirimler, ilgili iş işleminin (talep oluşturma/onay/ret/iptal, teslim, eşleşme) transaction'ı
 *       içinde oluşturulur; iş işlemi rollback olursa bildirim de oluşmaz, bildirim oluşturma hatası da
 *       iş işlemini geri alır (güçlü tutarlılık).</li>
 *   <li>Kullanıcının beklediği sonuçlar (kayıp ilanına eşleşme, talep kararı, ilan incelemesi) ayrıca e-postayla
 *       duyurulur; bunu işlem kesinleşince {@link com.fynora.notification.mail.NotificationMailer} yapar.</li>
 *   <li>Aynı olay için aynı alıcıya ikinci bildirim oluşturulmaz
 *       ({@code recipient + type + referenceType + referenceId} tekrar kontrolü).</li>
 *   <li>Alıcılar daima sunucu tarafında belirlenir; istemciden alıcı bilgisi kabul edilmez.</li>
 *   <li>İçerikler yalnızca güvenli, işlemsel bilgiler içerir; e-posta/telefon/kanıt/onay kodu/yönetici notu asla yazılmaz.</li>
 * </ul>
 */
@Service
public class NotificationService {

    static final String REF_MATCH_SUGGESTION = "MatchSuggestion";
    static final String REF_OWNERSHIP_CLAIM = "OwnershipClaim";
    static final String REF_ITEM_REPORT = "ItemReport";
    static final String REF_FLAGGED_REPORT = "FlaggedReport";
    static final String REPORT_HIDDEN_TITLE = "İlanınız geçici olarak gizlendi";
    static final String REPORT_HIDDEN_CONTENT = "Birden fazla kullanıcı ilanınızda kişisel bilgi veya uygunsuz içerik "
            + "olduğunu bildirdi. Yetkili inceleyip karar verecek; sorun yoksa ilan yeniden yayınlanır.";
    static final String REPORT_FLAGGED_TITLE = "Bildirilen ilan incelemenizi bekliyor";
    static final String REPORT_FLAGGED_CONTENT = "Birden fazla kullanıcı bir ilanın sorunlu olduğunu bildirdi. "
            + "İlanı inceleyip kararınızı verin.";
    /** Bulan kişinin ilanındaki teslim adımları; ilan inceleme bildiriminin yerine geçmesin diye ayrıdır. */
    static final String REF_FOUND_REPORT = "FoundReport";
    static final String REF_DIRECT_PROBLEM = "DirectProblem";
    static final String REF_PRIVACY_REQUEST = "PrivacyRequest";
    static final String REF_PRIVACY_ANSWER = "PrivacyAnswer";
    static final int MAX_PAGE_SIZE = 100;
    static final Set<String> SORTABLE_FIELDS = Set.of("id", "createdAt", "readAt", "type", "isRead");

    // Güvenli, sabit bildirim metinleri (kullanıcıya/kişiye özel hassas veri içermez).
    static final String MATCH_TITLE = "Yeni eşleşme önerisi";
    static final String MATCH_CONTENT = "İlanlarınızdan biri için olası bir eşleşme bulundu. "
            + "Ayrıntılar için eşleşmelerinizi kontrol edin.";
    static final String CLAIM_CREATED_TITLE = "Yeni sahiplik talebi";
    static final String CLAIM_CREATED_CONTENT = "Yeni bir sahiplik talebi oluşturuldu. "
            + "İncelemek için talep yönetimi ekranınızı kullanın.";
    public static final String CLAIM_APPROVED_TITLE = "Sahiplik talebiniz onaylandı";
    public static final String CLAIM_APPROVED_CONTENT = "Sahiplik talebiniz onaylandı. Teslim henüz tamamlanmadı; "
            + "eşyanızı teslim almak için kurum yönetiminin teslim sürecini tamamlaması gerekiyor.";
    static final String CLAIM_REJECTED_TITLE = "Sahiplik talebiniz reddedildi";
    static final String CLAIM_REJECTED_CONTENT = "Sahiplik talebiniz reddedildi. "
            + "İnceleme bilgilerinizi talebiniz üzerinden görüntüleyebilirsiniz.";
    public static final String CLAIM_AUTO_REJECTED_APPROVAL_CONTENT = "Sahiplik talebiniz reddedildi: Aynı ilan için "
            + "başka bir sahiplik talebi onaylandı. Detayları talebiniz üzerinden görüntüleyebilirsiniz.";
    public static final String CLAIM_AUTO_REJECTED_HANDOVER_CONTENT = "Sahiplik talebiniz reddedildi: İlgili eşya başka bir "
            + "talep sahibine teslim edildi. Detayları talebiniz üzerinden görüntüleyebilirsiniz.";
    static final String CLAIM_CANCELLED_TITLE = "Sahiplik talebi iptal edildi";
    static final String CLAIM_CANCELLED_CONTENT = "Bir sahiplik talebi, talep sahibi tarafından iptal edildi.";
    static final String HANDOVER_TITLE = "Teslim tamamlandı";
    static final String HANDOVER_CONTENT = "Eşyanızın teslimi tamamlandı ve sahiplik süreciniz kapatıldı.";

    static final String REPORT_APPROVED_TITLE = "İlanınız yayında";
    static final String REPORT_APPROVED_CONTENT = "İlanınız incelendi ve yayına alındı. "
            + "Olası eşleşmeleri ilan sayfanızdan takip edebilirsiniz.";
    static final String REPORT_REJECTED_TITLE = "İlanınız yayınlanmadı";
    static final String REPORT_REJECTED_CONTENT = "İlanınız incelendi ve yayınlanmadı. Nedenini ilan sayfanızda "
            + "görebilir, ilanı düzeltip yeniden incelemeye gönderebilirsiniz.";

    private final NotificationRepository notificationRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final ApplicationEventPublisher events;

    public NotificationService(NotificationRepository notificationRepository,
                               InstitutionMembershipRepository membershipRepository,
                               UserRepository userRepository,
                               CurrentUserService currentUserService,
                               ApplicationEventPublisher events) {
        this.notificationRepository = notificationRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
        this.events = events;
    }

    // --- Olay tetikleyicileri (iş transaction'ı içinde çağrılır) ---

    /** Yeni eşleşme önerisi oluştuğunda her iki ilanın sahibine bildirim oluşturur. */
    @Transactional
    public void notifyMatchSuggested(MatchSuggestion suggestion) {
        if (suggestion == null || suggestion.getId() == null) {
            return;
        }
        Map<Long, User> recipients = new LinkedHashMap<>();
        addRecipient(recipients, suggestion.getLostReport() != null ? suggestion.getLostReport().getReporter() : null);
        addRecipient(recipients, suggestion.getFoundReport() != null ? suggestion.getFoundReport().getReporter() : null);
        User lostOwner = suggestion.getLostReport() != null ? suggestion.getLostReport().getReporter() : null;
        for (User recipient : recipients.values()) {
            boolean created = createIfAbsent(recipient, NotificationType.MATCH_SUGGESTED, MATCH_TITLE, MATCH_CONTENT,
                    REF_MATCH_SUGGESTION, suggestion.getId());
            // E-posta yalnızca eşyasını arayan kişiye gider; bulan kişinin yapacağı bir işlem yoktur.
            if (created && lostOwner != null && recipient.getId().equals(lostOwner.getId())) {
                events.publishEvent(new NotificationMailEvent(recipient.getId(), MATCH_TITLE, MATCH_CONTENT,
                        "/panel/ilanlarim/" + suggestion.getLostReport().getId(), true));
            }
        }
    }

    /** Yeni sahiplik talebi: ilgili kurumun yöneticileri (kurumu boş ilanlarda SUPER_ADMIN'ler) bilgilendirilir. */
    @Transactional
    public void notifyClaimCreated(OwnershipClaim claim) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        if (isDirect(claim)) {
            notifyFinder(claim, "İlanınıza cevap geldi", "Bir kişi bulduğunuz eşyanın sahibi olduğunu yazdı. "
                    + "Cevabını okuyup doğru olup olmadığına karar verin.");
            return;
        }
        for (User manager : managersForClaim(claim)) {
            createIfAbsent(manager, NotificationType.CLAIM_CREATED, CLAIM_CREATED_TITLE, CLAIM_CREATED_CONTENT,
                    REF_OWNERSHIP_CLAIM, claim.getId());
        }
    }

    /** Talep onayı: talep sahibine teslimin henüz tamamlanmadığı açıkça belirtilir. */
    @Transactional
    public void notifyClaimApproved(OwnershipClaim claim) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        if (isDirect(claim)) {
            boolean atDesk = claim.getItemReport().getHandoverMode() == HandoverMode.SECURITY_DESK;
            notifyOwner(claim, "Cevabınız kabul edildi", atDesk
                    ? "Eşyanın bırakıldığı yeri talep sayfanızda görebilirsiniz."
                    : "Eşyayı bulan kişi cevabınızı kabul etti. Talep sayfanızdan buluşma yeri ve saatini ayarlayın.");
            return;
        }
        notifyClaimant(claim, NotificationType.CLAIM_APPROVED, CLAIM_APPROVED_TITLE, CLAIM_APPROVED_CONTENT);
    }

    /** Talep reddi: talep sahibine yalnızca güvenli genel açıklama gönderilir. */
    @Transactional
    public void notifyClaimRejected(OwnershipClaim claim) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        notifyClaimant(claim, NotificationType.CLAIM_REJECTED, CLAIM_REJECTED_TITLE, CLAIM_REJECTED_CONTENT);
    }

    /**
     * Başka bir talebin onaylanması veya teslim tamamlanması nedeniyle otomatik reddedilen talebin
     * sahibine güvenli, sabit içerikli CLAIM_REJECTED bildirimi oluşturur. Yönetici karar notu,
     * kanıt bilgisi veya kişisel veri içermez; aynı talep için ikinci bildirim üretilmez.
     */
    @Transactional
    public void notifyClaimAutoRejected(OwnershipClaim claim, boolean dueToHandover) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        String content = dueToHandover ? CLAIM_AUTO_REJECTED_HANDOVER_CONTENT : CLAIM_AUTO_REJECTED_APPROVAL_CONTENT;
        notifyClaimant(claim, NotificationType.CLAIM_REJECTED, CLAIM_REJECTED_TITLE, content);
    }

    /** Talep iptali: yalnızca ilgili kurum yöneticileri / SUPER_ADMIN bilgilendirilir. */
    @Transactional
    public void notifyClaimCancelled(OwnershipClaim claim) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        if (isDirect(claim)) {
            notifyFinder(claim, "Bir cevap geri çekildi", "Eşyanın sahibi olduğunu yazan kişi talebini iptal etti. "
                    + "İlanınız yayında kalmaya devam ediyor.");
            return;
        }
        for (User manager : managersForClaim(claim)) {
            createIfAbsent(manager, NotificationType.CLAIM_CANCELLED, CLAIM_CANCELLED_TITLE,
                    CLAIM_CANCELLED_CONTENT, REF_OWNERSHIP_CLAIM, claim.getId());
        }
    }

    /**
     * Teslim tamamlandı: talep sahibine tek bir {@code HANDOVER_COMPLETED} bildirimi oluşturulur.
     * Aynı olay için ayrıca {@code CLAIM_COMPLETED} üretilmez (duplicate bildirim engeli).
     */
    @Transactional
    public void notifyHandoverCompleted(OwnershipClaim claim) {
        if (claim == null || claim.getId() == null) {
            return;
        }
        createIfAbsent(claim.getClaimant(), NotificationType.HANDOVER_COMPLETED, HANDOVER_TITLE,
                HANDOVER_CONTENT, REF_OWNERSHIP_CLAIM, claim.getId());
    }

    /**
     * İlan inceleme sonucu ilan sahibine bildirilir. İnceleme notu bildirime yazılmaz, ilan sayfasında görünür.
     * Aynı ilan düzeltilip yeniden incelenebildiği için önceki sonuç bildirimi son sonuçla değiştirilir.
     * Türler veritabanında CHECK kısıtıyla sabit olduğundan yeni tür eklenmez, {@code SYSTEM} kullanılır.
     */
    @Transactional
    public void notifyReportReviewed(ItemReport report, boolean approved) {
        if (report == null || report.getId() == null || report.getReporter() == null
                || report.getReporter().getId() == null) {
            return;
        }
        Long recipientId = report.getReporter().getId();
        String type = NotificationType.SYSTEM.name();
        String title = approved ? REPORT_APPROVED_TITLE : REPORT_REJECTED_TITLE;
        String content = approved ? REPORT_APPROVED_CONTENT : REPORT_REJECTED_CONTENT;
        try {
            int written = notificationRepository.replaceExisting(recipientId, type, title, content,
                    REF_ITEM_REPORT, report.getId());
            if (written == 0) {
                written = notificationRepository.insertIfAbsent(recipientId, type, title, content,
                        REF_ITEM_REPORT, report.getId());
            }
            if (written > 0) {
                events.publishEvent(new NotificationMailEvent(recipientId, title, content,
                        "/panel/ilanlarim/" + report.getId(), false));
            }
        } catch (RuntimeException e) {
            throw new NotificationCreationException(type, REF_ITEM_REPORT, report.getId(), e);
        }
    }

    /** Kullanıcı bildirimleriyle gizlenen ilanın sahibine; kimin bildirdiği yazılmaz. */
    @Transactional
    public void notifyReportHidden(ItemReport report) {
        renew(report.getReporter(), REPORT_HIDDEN_TITLE, REPORT_HIDDEN_CONTENT, REF_ITEM_REPORT, report.getId(),
                "/panel/ilanlarim/" + report.getId());
    }

    /** Yeterli sayıda kullanıcının bildirdiği ilan, onu yöneten kişilerin önüne düşer. */
    @Transactional
    public void notifyReportFlagged(ItemReport report) {
        for (User manager : managersOf(report.getInstitution())) {
            renew(manager, REPORT_FLAGGED_TITLE, REPORT_FLAGGED_CONTENT, REF_FLAGGED_REPORT, report.getId(), null);
        }
    }

    /** Buluşma önerisi veya kabulü karşı tarafa bildirilir; yer ve saat bildirime yazılmaz. */
    @Transactional
    public void notifyMeeting(OwnershipClaim claim, boolean toFinder, boolean accepted) {
        String title = accepted ? "Buluşma kesinleşti" : "Buluşma önerisi geldi";
        String content = accepted ? "Önerdiğiniz yer ve saat kabul edildi. Ayrıntılar sayfanızda."
                : "Karşı taraf yer ve saat önerdi. Kabul edebilir veya başka bir saat önerebilirsiniz.";
        notifySide(claim, toFinder, title, content);
    }

    @Transactional
    public void notifyDirectCompleted(OwnershipClaim claim, boolean toFinder) {
        notifySide(claim, toFinder, HANDOVER_TITLE, "Eşyanın teslim edildiği bildirildi ve ilan kapandı. "
                + "Bir yanlışlık varsa sayfanızdan sorun bildirin.");
    }

    /** Bırakılan yer bildirime yazılmaz; talep sayfasında görünür. */
    @Transactional
    public void notifyDroppedOff(OwnershipClaim claim) {
        notifyOwner(claim, "Eşyanız görevliye bırakıldı", "Bulan kişi eşyayı elden vermek yerine bir görevliye "
                + "bıraktı. Nereden alacağınızı talep sayfanızda görebilirsiniz.");
    }

    /** Elden teslimde anlaşmazlık: karar süper yöneticiye kalır. */
    @Transactional
    public void notifyDirectProblem(OwnershipClaim claim) {
        for (User admin : managersOf(null)) {
            renew(admin, "Teslimde sorun bildirildi", "Taraflardan biri doğrudan teslimde sorun yaşadığını bildirdi. "
                    + "Talebi inceleyip karar verin.", REF_DIRECT_PROBLEM, claim.getId(),
                    "/yonetim/talepler/" + claim.getId());
        }
    }

    private void notifySide(OwnershipClaim claim, boolean toFinder, String title, String content) {
        if (toFinder) {
            notifyFinder(claim, title, content);
        } else {
            notifyOwner(claim, title, content);
        }
    }

    private void notifyFinder(OwnershipClaim claim, String title, String content) {
        Long reportId = claim.getItemReport().getId();
        renew(claim.getItemReport().getReporter(), title, content, REF_FOUND_REPORT, reportId,
                "/panel/ilanlarim/" + reportId);
    }

    private void notifyOwner(OwnershipClaim claim, String title, String content) {
        renew(claim.getClaimant(), title, content, REF_OWNERSHIP_CLAIM, claim.getId(),
                "/panel/taleplerim/" + claim.getId());
    }

    private static boolean isDirect(OwnershipClaim claim) {
        return claim.getItemReport() != null && claim.getItemReport().isDirectHandover();
    }

    /** Aynı kayda ait önceki bildirimi yeniler; {@code mailPath} boşsa e-posta gönderilmez. */
    private void renew(User recipient, String title, String content, String referenceType, Long referenceId,
                       String mailPath) {
        String type = NotificationType.SYSTEM.name();
        int written = notificationRepository.replaceExisting(recipient.getId(), type, title, content, referenceType,
                referenceId);
        if (written == 0) {
            written = notificationRepository.insertIfAbsent(recipient.getId(), type, title, content, referenceType,
                    referenceId);
        }
        if (written > 0 && mailPath != null) {
            events.publishEvent(new NotificationMailEvent(recipient.getId(), title, content, mailPath, false));
        }
    }

    /** Yeni KVKK başvurusu: yanıt süresi işlediği için süper yöneticilere e-postayla da duyurulur. */
    @Transactional
    public void notifyPrivacyRequestCreated(Long requestId) {
        for (User admin : userRepository.findByGlobalRoleAndStatus(User.GlobalRole.SUPER_ADMIN, UserStatus.ACTIVE)) {
            notifyPrivacy(admin, "Yeni KVKK başvurusu", "Bir kullanıcı kişisel verileriyle ilgili başvuruda bulundu. "
                    + "Kanun gereği en geç 30 gün içinde yanıtlanmalıdır.", "/yonetim/kvkk", requestId);
        }
    }

    /** Yanıt metni bildirime yazılmaz; kullanıcı başvuru sayfasında okur. */
    @Transactional
    public void notifyPrivacyRequestAnswered(User recipient, Long requestId) {
        notifyPrivacy(recipient, "KVKK başvurunuz yanıtlandı",
                "Kişisel verilerinizle ilgili başvurunuz yanıtlandı. Yanıtı başvuru sayfanızda okuyabilirsiniz.",
                "/panel/kvkk", requestId);
    }

    private void notifyPrivacy(User recipient, String title, String content, String path, Long requestId) {
        // Kendi başvurusunu yanıtlayan yöneticide iki bildirim çakışmasın diye tür yola göre ayrılır.
        String reference = path.startsWith("/yonetim") ? REF_PRIVACY_REQUEST : REF_PRIVACY_ANSWER;
        if (createIfAbsent(recipient, NotificationType.SYSTEM, title, content, reference, requestId)) {
            events.publishEvent(new NotificationMailEvent(recipient.getId(), title, content, path, false));
        }
    }

    // --- Kullanıcı sorguları ---

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listMy(Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        // Yalnızca oturum açmış kullanıcının bildirimleri; varsayılan sıralama en yeni önce.
        return notificationRepository.findByRecipientId(user.getId(), sanitize(pageable))
                .map(NotificationResponse::of);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount() {
        User user = currentUserService.requireCurrentUser();
        return new UnreadCountResponse(notificationRepository.countByRecipientIdAndIsReadFalse(user.getId()));
    }

    @Transactional
    public NotificationResponse markRead(Long notificationId) {
        User user = currentUserService.requireCurrentUser();
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> ApiException.notFound("Bildirim bulunamadı."));
        requireRecipient(notification, user);
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notificationRepository.saveAndFlush(notification);
        }
        return NotificationResponse.of(notification);
    }

    @Transactional
    public ReadAllResponse markAllRead() {
        User user = currentUserService.requireCurrentUser();
        int updated = notificationRepository.markAllReadForRecipient(user.getId(), Instant.now());
        return new ReadAllResponse(updated);
    }

    // --- Yardımcılar ---

    /** Talep kararını sahibine bildirir ve e-posta için duyurur. */
    private void notifyClaimant(OwnershipClaim claim, NotificationType type, String title, String content) {
        if (createIfAbsent(claim.getClaimant(), type, title, content, REF_OWNERSHIP_CLAIM, claim.getId())) {
            events.publishEvent(new NotificationMailEvent(claim.getClaimant().getId(), title, content,
                    "/panel/taleplerim/" + claim.getId(), false));
        }
    }

    /** @return bildirim yeni oluşturulduysa {@code true}, zaten varsa {@code false} */
    private boolean createIfAbsent(User recipient, NotificationType type, String title, String content,
                                   String referenceType, Long referenceId) {
        if (recipient == null || recipient.getId() == null) {
            return false;
        }
        try {
            // DB seviyesinde tekilleştirme: kısmi unique index + ON CONFLICT DO NOTHING.
            // Eşzamanlı ikinci yazma hata fırlatmadan 0 satır etkiler; ana transaction rollback olmaz.
            return notificationRepository.insertIfAbsent(
                    recipient.getId(), type.name(), title, content, referenceType, referenceId) > 0;
        } catch (RuntimeException e) {
            // Beklenmeyen DB hataları (unique dışı) güçlü tutarlılık gereği ana işlemi geri alır.
            throw new NotificationCreationException(type.name(), referenceType, referenceId, e);
        }
    }

    /**
     * Talep bildirimlerinin alıcıları sunucu tarafında belirlenir:
     * kurumlu talepte yalnızca o kurumun ACTIVE INSTITUTION_MANAGER'ları (kurum ACTIVE olmalı);
     * kurumu boş (genel) talepte yalnızca ACTIVE SUPER_ADMIN kullanıcılar. Sorgular tek adımda
     * filtre uygular (N+1 yok); SUSPENDED kullanıcılar ve STAFF/MEMBER rolleri hedeflenmez.
     */
    private List<User> managersForClaim(OwnershipClaim claim) {
        return managersOf(claim.getInstitution());
    }

    private List<User> managersOf(Institution institution) {
        Map<Long, User> recipients = new LinkedHashMap<>();
        if (institution != null) {
            Long institutionId = institution.getId();
            for (User manager : membershipRepository.findActiveManagersByInstitutionId(
                    institutionId, InstitutionRole.INSTITUTION_MANAGER,
                    InstitutionStatus.ACTIVE, UserStatus.ACTIVE)) {
                addRecipient(recipients, manager);
            }
        } else {
            for (User superAdmin : userRepository.findByGlobalRoleAndStatus(
                    User.GlobalRole.SUPER_ADMIN, UserStatus.ACTIVE)) {
                addRecipient(recipients, superAdmin);
            }
        }
        return List.copyOf(recipients.values());
    }

    private static void addRecipient(Map<Long, User> recipients, User user) {
        if (user != null && user.getId() != null) {
            recipients.putIfAbsent(user.getId(), user);
        }
    }

    private static void requireRecipient(Notification notification, User user) {
        if (notification.getRecipient() == null
                || !notification.getRecipient().getId().equals(user.getId())) {
            throw ApiException.forbidden("Bu bildirime erişim yetkiniz yok.");
        }
    }

    private static Pageable sanitize(Pageable pageable) {
        int page = Math.max(pageable.getPageNumber(), 0);
        int size = pageable.getPageSize() <= 0 ? 20 : Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        Sort sort = Sort.unsorted();
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw ApiException.badRequest("Geçersiz sıralama alanı: " + order.getProperty());
            }
            sort = sort.and(Sort.by(order.getDirection(), order.getProperty()));
        }
        if (sort.isUnsorted()) {
            sort = Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return PageRequest.of(page, size, sort);
    }
}
