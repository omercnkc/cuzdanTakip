package com.cuzdan.common.autoconfigure;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.InternalApiKeyFilter;
import com.cuzdan.common.security.JwtAuthenticationFilter;
import com.cuzdan.common.security.JwtValidator;
import com.cuzdan.common.security.PlaceholderSecrets;
import com.cuzdan.common.security.SecurityErrorWriter;
import com.cuzdan.common.security.TokenRevocationChecker;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.util.Assert;
import tools.jackson.databind.ObjectMapper;

/**
 * Servislerin varsayılan güvenlik zinciri (plan §6.2 – savunma derinliği).
 * Spring Boot'un kendi varsayılan zincirinden ÖNCE yüklenir; servis kendi SecurityFilterChain'ini
 * tanımlarsa bu zincir geri çekilir (@ConditionalOnMissingBean).
 */
@AutoConfiguration(
        after = CommonJwtAutoConfiguration.class,
        beforeName = {
                "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
                "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
                "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
                "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration"
        })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(SecurityFilterChain.class)
@EnableMethodSecurity
public class CommonSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SecurityErrorWriter securityErrorWriter(ObjectMapper objectMapper) {
        return new SecurityErrorWriter(objectMapper);
    }

    /**
     * Form/basic login kullanılmıyor; bu bean Spring Boot'un "generated security password" üreten
     * in-memory kullanıcısını devre dışı bırakır. auth-service gerekirse kendi bean'ini tanımlar.
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationManager noopAuthenticationManager() {
        return authentication -> {
            throw new ProviderNotFoundException("Kullanıcı adı/şifre doğrulaması bu serviste yok; JWT kullanılır");
        };
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain commonSecurityFilterChain(HttpSecurity http, CommonSecurityProperties properties,
                                                         JwtValidator jwtValidator,
                                                         SecurityErrorWriter errorWriter,
                                                         ObjectProvider<TokenRevocationChecker> revocationChecker)
            throws Exception {
        Assert.hasText(properties.getInternalApiKey(), "cuzdan.security.internal-api-key (INTERNAL_API_KEY) tanımlı olmalı");
        PlaceholderSecrets.warnIfPlaceholder("INTERNAL_API_KEY", properties.getInternalApiKey());
        String[] publicPaths = properties.allPublicPaths().toArray(String[]::new);

        // Filtreler bean DEĞİL: bean olsalardı Boot onları servlet filtresi olarak bir kez daha kaydederdi.
        var internalFilter = new InternalApiKeyFilter(properties.getInternalApiKey(), errorWriter);
        var jwtFilter = new JwtAuthenticationFilter(jwtValidator, errorWriter, properties.allPublicPaths(),
                revocationChecker.getIfAvailable());

        return http
                .csrf(AbstractHttpConfigurer::disable)          // cookie oturumu yok, token tabanlı
                .cors(AbstractHttpConfigurer::disable)          // CORS yalnızca gateway'de
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(publicPaths).permitAll()
                        .requestMatchers("/internal/**").hasAuthority(InternalApiKeyFilter.ROLE_INTERNAL)
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) ->
                                errorWriter.write(req, res, CommonErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((req, res, e) ->
                                errorWriter.write(req, res, CommonErrorCode.ACCESS_DENIED)))
                .addFilterBefore(internalFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(jwtFilter, InternalApiKeyFilter.class)
                .build();
    }
}
