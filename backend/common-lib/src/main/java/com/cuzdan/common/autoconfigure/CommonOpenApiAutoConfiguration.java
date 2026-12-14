package com.cuzdan.common.autoconfigure;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * Servislerin OpenAPI dokümanına ortak ayarlar (Faz 8.3). Dokümanlar gateway'deki tek Swagger arayüzünden okunur
 * (http://localhost/api/docs), bu yüzden:
 * <ul>
 *   <li><b>servers = "/":</b> springdoc varsayılan olarak isteğin geldiği adresi (servisin iç adresi, ör.
 *       http://172.25.0.8:8081) yazar; "Try it out" o adrese gider ve tarayıcıdan ulaşılamaz. "/" ile istekler
 *       sayfanın açıldığı köke, yani gateway'e gider.</li>
 *   <li><b>bearerAuth:</b> "Authorize" düğmesi; login yanıtındaki accessToken yapıştırılır.</li>
 *   <li><b>/internal/** gizlenir:</b> servisler arası uçlar dışarıya kapalıdır (gateway 404 döner),
 *       dokümanda görünmeleri yanıltıcı olurdu.</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "org.springdoc.core.customizers.OpenApiCustomizer")
public class CommonOpenApiAutoConfiguration {

    static final String BEARER = "bearerAuth";

    @Bean
    public OpenApiCustomizer cuzdanOpenApiCustomizer(@Value("${spring.application.name:servis}") String applicationName) {
        return openApi -> {
            openApi.setServers(List.of(new Server().url("/").description("API Gateway")));
            openApi.info(new Info()
                    .title("Cüzdan Takip – " + applicationName)
                    .version("1.0")
                    .description("Tüm istekler gateway üzerinden gider. Korumalı uçlar için önce /api/auth/login ile "
                            + "giriş yapıp accessToken değerini \"Authorize\" penceresine yapıştırın."));
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            openApi.getComponents().addSecuritySchemes(BEARER, new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
            openApi.addSecurityItem(new SecurityRequirement().addList(BEARER));
            if (openApi.getPaths() != null) {
                openApi.getPaths().keySet().removeIf(path -> path.startsWith("/internal"));
                removeUnusedTags(openApi);
            }
        };
    }

    /** Yolları kaldırılan controller'ların başlıkları (ör. "Internal - Users") boş grup olarak kalmasın. */
    static void removeUnusedTags(OpenAPI openApi) {
        if (openApi.getTags() == null) {
            return;
        }
        Set<String> used = openApi.getPaths().values().stream()
                .flatMap(item -> item.readOperations().stream())
                .filter(operation -> operation.getTags() != null)
                .flatMap(operation -> operation.getTags().stream())
                .collect(Collectors.toSet());
        // Yeni liste: gelen liste değiştirilemez (immutable) olabilir
        openApi.setTags(openApi.getTags().stream().filter(tag -> used.contains(tag.getName())).toList());
    }
}
