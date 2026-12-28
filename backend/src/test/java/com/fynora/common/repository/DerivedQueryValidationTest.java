package com.fynora.common.repository;

import static org.assertj.core.api.Assertions.assertThatCode;

import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.repository.ItemPrivateDetailRepository;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.user.repository.UserRepository;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.repository.query.parser.PartTree;

/**
 * Tüm repository'lerin türetilmiş sorgu metot adlarının, entity alanlarıyla
 * eşleştiğini veritabanı bağlantısı olmadan doğrular.
 *
 * <p>Spring Data, türetilmiş sorguları application context başlangıcında çözer;
 * property adı entity'deki alan adıyla uyuşmazsa
 * {@code No property 'x' found for type 'Y'} hatası oluşur. Bu test, aynı
 * çözümleme mantığını ({@link PartTree}) doğrudan çalıştırarak bu hata sınıfını
 * derleme/test aşamasında yakalar.</p>
 */
class DerivedQueryValidationTest {

    static Stream<Class<?>> repositories() {
        return Stream.of(
                UserRepository.class,
                InstitutionRepository.class,
                InstitutionMembershipRepository.class,
                CategoryRepository.class,
                ItemReportRepository.class,
                ReportPhotoRepository.class,
                ItemPrivateDetailRepository.class,
                MatchSuggestionRepository.class,
                OwnershipClaimRepository.class,
                ClaimEvidenceRepository.class,
                HandoverRepository.class,
                NotificationRepository.class,
                com.fynora.privacy.repository.AccessRecordRepository.class,
                com.fynora.privacy.repository.DiscardedFileRepository.class,
                com.fynora.privacy.repository.DisposalRecordRepository.class,
                com.fynora.privacy.repository.PrivacyNoticeViewRepository.class,
                com.fynora.privacy.repository.PrivacyRequestRepository.class);
    }

    @ParameterizedTest
    @MethodSource("repositories")
    void derivedQueryMethodNames_resolveAgainstEntityFields(Class<?> repositoryInterface) {
        Class<?> domainType = resolveDomainType(repositoryInterface);

        for (Method method : repositoryInterface.getDeclaredMethods()) {
            // Türetilmiş sorgular "By" içerir; CRUD/Specification üzerine yazımları (ör. findAll) türetilmiş sorgu değildir.
            if (!method.getName().contains("By")) {
                continue;
            }
            assertThatCode(() -> new PartTree(method.getName(), domainType))
                    .as("%s.%s türetilmiş sorgusu %s entity'sinde çözümlenemeli",
                            repositoryInterface.getSimpleName(), method.getName(), domainType.getSimpleName())
                    .doesNotThrowAnyException();
        }
    }

    private Class<?> resolveDomainType(Class<?> repositoryInterface) {
        try {
            ParameterizedType superType = (ParameterizedType) repositoryInterface.getGenericInterfaces()[0];
            return (Class<?>) superType.getActualTypeArguments()[0];
        } catch (Exception e) {
            throw new IllegalStateException(
                    repositoryInterface.getName() + " için domain türü çözümlenemedi", e);
        }
    }
}
