package com.fynora.privacy.config;

import com.fynora.privacy.entity.AccessRecord;
import com.fynora.privacy.repository.AccessRecordRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Yöneticilerin kişisel veri içeren tekil kayıtlara (ilan, talep, kanıt, başvuru) erişimini kaydeder.
 * Liste sayfaları kaydedilmez. Kayıt hatası yöneticinin işlemini engellemez.
 */
@Configuration
public class AccessRecordConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(AccessRecordConfig.class);
    private static final Pattern RECORDED =
            Pattern.compile("/api/admin/[a-z-]+/\\d+(/.*)?|/api/claims/\\d+/evidences/\\d+");

    private final ObjectProvider<AccessRecordRepository> repository;

    public AccessRecordConfig(ObjectProvider<AccessRecordRepository> repository) {
        this.repository = repository;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                        Exception ex) {
                record(request, response);
            }
        }).addPathPatterns("/api/admin/**", "/api/claims/**");
    }

    private void record(HttpServletRequest request, HttpServletResponse response) {
        String path = request.getRequestURI();
        Authentication actor = SecurityContextHolder.getContext().getAuthentication();
        AccessRecordRepository records = repository.getIfAvailable();
        if (records == null || actor == null || path.length() > 200 || !RECORDED.matcher(path).matches()
                || actor.getAuthorities().stream().noneMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority())
                        || "ROLE_INSTITUTION_MANAGER".equals(a.getAuthority()))) {
            return;
        }
        try {
            records.save(new AccessRecord(Long.valueOf(actor.getName()), request.getMethod(), path,
                    response.getStatus()));
        } catch (RuntimeException e) {
            log.error("Yönetici erişim kaydı yazılamadı: {}", e.getClass().getSimpleName());
        }
    }
}
