package ru.kafpin.eventplanner.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Comparator;
import java.util.List;

@Configuration
public class OpenApiConfig {

    private static final List<String> TAG_ORDER = List.of(
            "1. Аутентификация",
            "2. Справочники",
            "3. Профиль и Друзья",
            "4. Шаблоны",
            "5. Мероприятия",
            "6. Голосование",
            "7. Задачи и Брони",
            "8. Чат",
            "9. Финансы и Отчеты",
            "10. Панель Администратора",
            "Регистрация устройств для уведомлений",
            "Системные шаблоны (администратор)",
            "Центр уведомлений"
    );

    @Bean
    public OpenAPI customOpenAPI() {
        final String securitySchemeName = "bearerAuth";
        return new OpenAPI()
                .info(new Info()
                        .title("EventPlanner REST API")
                        .version("1.0.0")
                        .description("Серверный программный интерфейс сервиса совместного планирования мероприятий"))
                .addSecurityItem(new SecurityRequirement().addList(securitySchemeName))
                .components(new Components()
                        .addSecuritySchemes(securitySchemeName,
                                new SecurityScheme()
                                        .name(securitySchemeName)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")));
    }

    @Bean
    public OpenApiCustomizer orderSwaggerTags() {
        return api -> {
            var tags = api.getTags();
            if (tags != null) {
                tags.sort(Comparator.comparingInt(tag -> {
                    int position = TAG_ORDER.indexOf(tag.getName());
                    return position < 0 ? TAG_ORDER.size() : position;
                }));
            }
        };
    }
}
