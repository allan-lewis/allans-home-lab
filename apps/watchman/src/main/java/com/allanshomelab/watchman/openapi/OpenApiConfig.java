package com.allanshomelab.watchman.openapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Shapes the generated OpenAPI document into the operator↔watchman contract (see
 * docs/contracts.md): every call outside {@code /api/public} needs a bearer token, and every
 * response field is required unless its record component is {@link Nullable}, in which case it may
 * also be {@code null}.
 */
@Configuration
class OpenApiConfig {

  static final String BEARER = "authentik";
  private static final String BASE_PACKAGE = "com.allanshomelab.watchman";

  @Bean
  OpenAPI watchmanOpenApi(ObjectProvider<BuildProperties> build) {
    var version = build.getIfAvailable() == null ? "dev" : build.getIfAvailable().getVersion();
    return new OpenAPI()
        // Relative, so the checked-in document names no particular host (springdoc would
        // otherwise add whichever URL it was fetched from).
        .servers(List.of(new Server().url("/")))
        .info(
            new Info()
                .title("watchman")
                .version(version)
                .description(
                    "The homelab's API. Everything under /api/public needs no token; every other"
                        + " call needs an Authentik access token for operator's application, from"
                        + " a member of homelab-operators."))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("An Authentik access token (RS256) for operator's app.")));
  }

  @Bean
  OpenApiCustomizer contractCustomizer() {
    var records = responseRecords();
    return openApi -> {
      openApi
          .getPaths()
          .forEach((path, item) ->
              item.readOperations()
                  .forEach(operation -> {
                    operation.setTags(null);
                    if (path.startsWith("/api/public/")) {
                      operation.setSecurity(List.of());
                    } else {
                      operation.setSecurity(List.of(new SecurityRequirement().addList(BEARER)));
                      operation
                          .getResponses()
                          .addApiResponse("401", new ApiResponse().description("No valid token"))
                          .addApiResponse(
                              "403",
                              new ApiResponse()
                                  .description("Valid token, but not in the required group"));
                    }
                  }));

      if (openApi.getComponents().getSchemas() != null) {
        openApi
            .getComponents()
            .getSchemas()
            .forEach((name, schema) -> {
              var record = records.get(name);
              if (record != null) {
                applyNullability(schema, record);
              }
            });
      }
    };
  }

  /** Every field is required; {@link Nullable} ones may also be {@code null}. */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static void applyNullability(Schema<?> schema, Class<?> record) {
    Map<String, Schema> properties = schema.getProperties();
    if (properties == null) {
      return;
    }
    var required = new ArrayList<String>();
    for (RecordComponent component : record.getRecordComponents()) {
      // @JsonProperty can't target a record component, so it lands on the accessor.
      var json = component.getAccessor().getAnnotation(JsonProperty.class);
      var name = json == null || json.value().isEmpty() ? component.getName() : json.value();
      Schema property = properties.get(name);
      if (property == null) {
        continue;
      }
      required.add(name);
      if (component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
        property.addType("null");
      }
    }
    required.sort(String::compareTo);
    schema.setRequired(required);
  }

  /** watchman's records, by simple name, which is what springdoc names their schemas. */
  private static Map<String, Class<?>> responseRecords() {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
    var records = new HashMap<String, Class<?>>();
    for (var candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
      var type = ClassUtils.resolveClassName(candidate.getBeanClassName(), null);
      records.put(type.getSimpleName(), type);
    }
    return records;
  }
}
