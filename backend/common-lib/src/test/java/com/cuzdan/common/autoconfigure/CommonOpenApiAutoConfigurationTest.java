package com.cuzdan.common.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommonOpenApiAutoConfigurationTest {

    private final CommonOpenApiAutoConfiguration config = new CommonOpenApiAutoConfiguration();

    private static OpenAPI sample() {
        return new OpenAPI()
                .servers(List.of(new Server().url("http://172.25.0.8:8081")))
                .paths(new Paths()
                        .addPathItem("/api/auth/login", new PathItem().post(new Operation().addTagsItem("Auth")))
                        .addPathItem("/internal/users/active-ids", new PathItem().get(new Operation().addTagsItem("Internal - Users"))))
                .tags(List.of(new Tag().name("Auth"), new Tag().name("Internal - Users")));
    }

    @Test
    void sunucuGatewayKokuOlur_internalYollarVeBosBasliklariGizlenir_bearerEklenir() {
        OpenAPI openApi = sample();

        config.cuzdanOpenApiCustomizer("auth-service").customise(openApi);

        assertThat(openApi.getServers()).extracting(Server::getUrl).containsExactly("/");
        assertThat(openApi.getPaths()).containsOnlyKeys("/api/auth/login");
        assertThat(openApi.getTags()).extracting(Tag::getName).containsExactly("Auth");
        assertThat(openApi.getInfo().getTitle()).isEqualTo("Cüzdan Takip – auth-service");
        assertThat(openApi.getComponents().getSecuritySchemes()).containsKey(CommonOpenApiAutoConfiguration.BEARER);
        assertThat(openApi.getSecurity()).hasSize(1);
    }
}
