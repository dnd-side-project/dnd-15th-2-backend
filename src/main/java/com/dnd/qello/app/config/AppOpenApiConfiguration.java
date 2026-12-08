package com.dnd.qello.app.config;

import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.media.Schema;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true")
class AppOpenApiConfiguration {

	@Bean
	OpenApiCustomizer appVersionPolicyNullability() {
		return spec -> {
			Schema<?> bootstrap = spec.getComponents().getSchemas().get("AppBootstrapResponse");
			if (bootstrap == null) {
				return;
			}
			Schema<?> policy = bootstrap.getProperties().get("versionPolicy");
			String ref = policy.get$ref();
			// In OAS 3.1, a sibling type of null would intersect (not extend) the $ref.
			policy.set$ref(null);
			var nullType = new Schema<>();
			nullType.setTypes(Set.of("null"));
			policy.setAnyOf(List.of(new Schema<>().$ref(ref), nullType));
		};
	}
}
