package com.buddy.api.commons.configurations.swagger;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.time.ZoneId;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerApiConfig {

    private static final String BEARER_AUTH = "bearerAuth";
    private static final String COOKIE_AUTH = "cookieAuth";
    private static final String ACCESS_TOKEN_COOKIE = "access_token";
    private final BuildProperties buildProperties;

    public SwaggerApiConfig(final BuildProperties buildProperties) {
        this.buildProperties = buildProperties;
    }

    @Bean
    public OpenAPI swaggerApi() {
        return new OpenAPI()
            .components(new Components()
                .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                    .name(BEARER_AUTH)
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
                    .description("JWT Authorization header using the Bearer scheme."))
                .addSecuritySchemes(COOKIE_AUTH, new SecurityScheme()
                    .name(ACCESS_TOKEN_COOKIE)
                    .type(SecurityScheme.Type.APIKEY)
                    .in(SecurityScheme.In.COOKIE)
                    .description("HttpOnly access_token cookie set by POST /v1/auth/login "
                        + "and POST /v1/auth/refresh. The browser sends it automatically.")))
            .info(new Info()
                .title("Buddy API")
                .description("API for managing adoptions, pets, and shelters. "
                    + "Artifact: " + buildProperties.getArtifact()
                    + " | Version: " + buildProperties.getVersion()
                    + " | Build Time: "
                    + buildProperties.getTime().atZone(ZoneId.systemDefault()))
                .version(buildProperties.getVersion())
                .contact(new io.swagger.v3.oas.models.info.Contact()
                    .name("Buddy API Team")
                    .email("buddy.contato.app@gmail.com")
                    .url("https://buddyclient.vercel.app/contact"))
                .license(getLicense()))
            .externalDocs(new io.swagger.v3.oas.models.ExternalDocumentation()
                .description("Project Documentation & Source Code")
                .url("https://github.com/hywenklis/buddy-api"))
            .addSecurityItem(new SecurityRequirement().addList(COOKIE_AUTH))
            .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    private License getLicense() {
        return new License()
            .name("Licença GNU Affero General Public License v3.0 (Copyright 2024 Hywenklis)")
            .url("https://www.gnu.org/licenses/agpl-3.0.html");
    }
}
