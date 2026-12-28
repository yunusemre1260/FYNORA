package com.fynora.security;

import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.user.repository.UserRepository;
import tools.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless, JWT tabanlı API güvenliği.
 *
 * <ul>
 *   <li>Kimlik doğrulama mekanizması: Bearer JWT (HS256). İmzalama anahtarı
 *       {@code JWT_SECRET} ortam değişkeninden okunur ({@link JwtProperties}).</li>
 *   <li>{@code GET /api/health} (izleme) ve {@code /api/auth/**} (kayıt/giriş) herkese açıktır.</li>
 *   <li>Diğer tüm istekler geçerli bir access token ister; aksi hâlde HTTP 401/403
 *       döner (standart {@code ErrorResponse} gövdesi ile).</li>
 *   <li>Oturum kurulmaz (stateless) ve CSRF koruması kapalıdır: tarayıcı oturumu/çerezi
 *       kullanılmayan, token başlığı ile çalışan bir API için CSRF riski söz konusu değildir.</li>
 *   <li>CORS herkese açık olacak şekilde yapılandırılmaz; varsayılan (kapalı) kalır.</li>
 * </ul>
 *
 * <p>Yetkilendirme modeli: token'daki {@code role} talebi (global rol)
 * {@code ROLE_<ROL>} yetkisine dönüşür. Kurum bazlı roller
 * {@link com.fynora.institution.entity.InstitutionMembership} üzerinde ayrıca yönetilir;
 * global ve kurum yetkileri birbirine karıştırılmaz.</p>
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper objectMapper,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            @Value("${fynora.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource(allowedOrigins)))
                .csrf(csrf -> csrf.disable())
                // Sunucuya istek Railway'den http olarak gelir; ziyaretçinin https kullandığını bu başlık bildirir.
                .headers(headers -> headers.httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(false)
                        .maxAgeInSeconds(31_536_000)
                        .requestMatcher(request -> request.isSecure()
                                || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto")))))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers("/api/auth/**").permitAll()
                        // Merkezi kategori yönetimi yalnızca SUPER_ADMIN'e açıktır.
                        .requestMatchers("/api/admin/categories/**").hasRole("SUPER_ADMIN")
                        // Kurum ve yönetici atama işlemleri yalnızca SUPER_ADMIN'e açıktır.
                        .requestMatchers("/api/admin/institutions/**").hasRole("SUPER_ADMIN")
                        // KVKK başvuruları kimlik ve e-posta içerir; kurum yöneticileri göremez.
                        .requestMatchers("/api/admin/privacy-requests/**").hasRole("SUPER_ADMIN")
                        // İlan moderasyonu: SUPER_ADMIN veya kurum yöneticisi (kurum kapsamı serviste doğrulanır).
                        .requestMatchers("/api/admin/**").hasAnyRole("SUPER_ADMIN", "INSTITUTION_MANAGER")
                        // Herkese açık okuma uç noktaları.
                        .requestMatchers(HttpMethod.GET, "/api/categories", "/api/categories/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/institutions").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/reports", "/api/reports/*/photos/*").permitAll()
                        // "my" yolları herkese açık ilan desenine takılmadan önce kimlik doğrulama ister.
                        .requestMatchers(HttpMethod.GET, "/api/reports/my", "/api/reports/my/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/reports/*").permitAll()
                        .requestMatchers("/api/institutions/*/reports").hasAnyRole("SUPER_ADMIN", "INSTITUTION_MANAGER")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint(restAuthenticationEntryPoint(objectMapper)))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(restAuthenticationEntryPoint(objectMapper))
                        .accessDeniedHandler(restAccessDeniedHandler(objectMapper)));
        return http.build();
    }

    /** Tarayıcı istemcisi için sınırlı CORS yapılandırması (Authorization başlığıyla Bearer token). */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${fynora.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty()).toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setExposedHeaders(List.of("WWW-Authenticate"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    /**
     * Paylaşılan gizli anahtarla HS256 doğrulaması yapan decoder.
     * Anahtar çok kısa/eksikse başlangıçta ({@link JwtProperties} doğrulamasında) durur.
     */
    @Bean
    public JwtDecoder jwtDecoder(JwtProperties properties, ObjectProvider<UserRepository> userRepository) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(properties.secretKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // Varsayılan doğrulamalara (imza, exp, nbf) beklenen issuer ve oturum geçerliliği kontrolü eklenir.
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(JwtService.ISSUER),
                new SessionValidityValidator(userRepository)));
        return decoder;
    }

    /**
     * Token'daki {@code role} talebini {@code ROLE_<ROL>} yetkisine çevirir.
     * Global rol (USER/SUPER_ADMIN) ile kurum rolleri ayrı kavramlardır;
     * kurum yetkileri token'a taşınmaz, üyelik kayıtlarından çözümlenir.
     *
     * <p>Kullanıcı en az bir kurumda yöneticiyse {@code ROLE_INSTITUTION_MANAGER} yetkisi her istekte
     * veritabanından eklenir; yöneticilik kaldırıldığında token süresi beklenmeden geçersiz olur.
     * Hangi kurumu yönetebildiği ayrıca servis katmanında doğrulanır.</p>
     */
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter(
            ObjectProvider<InstitutionAccessService> institutionAccessService) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            if (role == null || role.isBlank()) {
                return List.of();
            }
            List<GrantedAuthority> authorities = new ArrayList<>();
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            if ("USER".equals(role)
                    && isInstitutionManager(institutionAccessService.getIfAvailable(), jwt.getSubject())) {
                authorities.add(new SimpleGrantedAuthority("ROLE_INSTITUTION_MANAGER"));
            }
            return authorities;
        });
        return converter;
    }

    private static boolean isInstitutionManager(InstitutionAccessService accessService, String subject) {
        if (accessService == null || subject == null) {
            return false;
        }
        try {
            return accessService.hasAnyManagerRole(Long.valueOf(subject));
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Şifreler BCrypt algoritması ile özetlenir; düz metin asla saklanmaz. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationEntryPoint restAuthenticationEntryPoint(ObjectMapper objectMapper) {
        return new RestAuthenticationEntryPoint(objectMapper);
    }

    @Bean
    public AccessDeniedHandler restAccessDeniedHandler(ObjectMapper objectMapper) {
        return new RestAccessDeniedHandler(objectMapper);
    }
}
