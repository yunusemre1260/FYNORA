package com.fynora.institution.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.dto.AdminInstitutionResponse;
import com.fynora.institution.dto.InstitutionRequest;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.entity.InstitutionMembership.InstitutionRole;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class InstitutionServiceTest {

    @Mock
    private InstitutionRepository institutionRepository;
    @Mock
    private InstitutionMembershipRepository membershipRepository;
    @Mock
    private UserRepository userRepository;

    private InstitutionService service;

    @BeforeEach
    void setUp() {
        service = new InstitutionService(institutionRepository, membershipRepository, userRepository);
    }

    @Test
    void create_normalizesCodeAndStartsActive() {
        when(institutionRepository.saveAndFlush(any(Institution.class))).thenAnswer(call -> call.getArgument(0));

        AdminInstitutionResponse response =
                service.create(new InstitutionRequest(" Tarsus Üniversitesi ", " TARSUS ", " ", " "));

        assertThat(response.name()).isEqualTo("Tarsus Üniversitesi");
        assertThat(response.code()).isEqualTo("tarsus");
        assertThat(response.contactEmail()).isNull();
        assertThat(response.active()).isTrue();
    }

    @Test
    void create_withExistingCode_isRejected() {
        when(institutionRepository.existsByCode("tarsus")).thenReturn(true);

        assertCode(() -> service.create(new InstitutionRequest("Başka", "Tarsus", null, null)),
                ErrorCode.DUPLICATE_RESOURCE);
        verify(institutionRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignManager_createsManagerMembership() {
        Institution institution = institution();
        User user = user(User.GlobalRole.USER, User.UserStatus.ACTIVE);
        when(institutionRepository.findById(1L)).thenReturn(Optional.of(institution));
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));

        service.assignManager(1L, " Ali@Example.com ");

        ArgumentCaptor<InstitutionMembership> captor = ArgumentCaptor.forClass(InstitutionMembership.class);
        verify(membershipRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo(InstitutionRole.INSTITUTION_MANAGER);
        assertThat(captor.getValue().getUser()).isSameAs(user);
        assertThat(captor.getValue().getInstitution()).isSameAs(institution);
    }

    @Test
    void assignManager_unknownOrSuspendedOrSuperAdmin_isRejected() {
        when(institutionRepository.findById(1L)).thenReturn(Optional.of(institution()));
        when(userRepository.findByEmail("yok@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("askida@example.com"))
                .thenReturn(Optional.of(user(User.GlobalRole.USER, User.UserStatus.SUSPENDED)));
        when(userRepository.findByEmail("super@example.com"))
                .thenReturn(Optional.of(user(User.GlobalRole.SUPER_ADMIN, User.UserStatus.ACTIVE)));

        assertCode(() -> service.assignManager(1L, "yok@example.com"), ErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> service.assignManager(1L, "askida@example.com"), ErrorCode.BUSINESS_RULE_VIOLATION);
        assertCode(() -> service.assignManager(1L, "super@example.com"), ErrorCode.BUSINESS_RULE_VIOLATION);
        verify(membershipRepository, never()).saveAndFlush(any());
    }

    @Test
    void removeManager_downgradesToMemberInsteadOfDeleting() {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setRole(InstitutionRole.INSTITUTION_MANAGER);
        when(institutionRepository.findById(1L)).thenReturn(Optional.of(institution()));
        when(membershipRepository.findByUserIdAndInstitutionId(5L, 1L)).thenReturn(Optional.of(membership));

        service.removeManager(1L, 5L);

        assertThat(membership.getRole()).isEqualTo(InstitutionRole.MEMBER);
        verify(membershipRepository, never()).delete(any());
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(expected);
    }

    private static Institution institution() {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", 1L);
        institution.setName("Tarsus Üniversitesi");
        institution.setCode("tarsus");
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institution;
    }

    private static User user(User.GlobalRole role, User.UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 5L);
        user.setEmail("ali@example.com");
        user.setFullName("Ali Veli");
        user.setGlobalRole(role);
        user.setStatus(status);
        return user;
    }
}
