package com.cuzdan.common.autoconfigure;

import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.JwtValidator;
import com.cuzdan.common.security.PlaceholderSecrets;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** Web türünden bağımsız: hem servlet servislerinde hem reaktif gateway'de JwtValidator sağlar. */
@AutoConfiguration
@EnableConfigurationProperties(CommonSecurityProperties.class)
public class CommonJwtAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "cuzdan.security", name = "jwt-secret")
    public JwtValidator jwtValidator(CommonSecurityProperties properties) {
        PlaceholderSecrets.warnIfPlaceholder("JWT_SECRET", properties.getJwtSecret());
        return new JwtValidator(properties.getJwtSecret());
    }
}
