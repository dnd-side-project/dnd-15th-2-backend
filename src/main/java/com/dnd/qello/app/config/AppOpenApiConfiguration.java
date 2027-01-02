package com.dnd.qello.app.config;

import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPatternParser;

import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.web.AppVersionGateFilter;
import com.dnd.qello.auth.config.SecurityConfiguration;

import static io.swagger.v3.oas.models.PathItem.HttpMethod.GET;
import static io.swagger.v3.oas.models.PathItem.HttpMethod.OPTIONS;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true")
class AppOpenApiConfiguration {

	private static final String ERROR_SCHEMA = "#/components/schemas/ApiErrorResponse";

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

	@Bean
	OpenApiCustomizer appVersionGateContract() {
		var appPath = PathPatternParser.defaultInstance.parse(SecurityConfiguration.API_PATH);
		var operatorPath = PathPatternParser.defaultInstance.parse(SecurityConfiguration.OPERATOR_API_PATH);
		return spec -> {
			if (spec.getPaths() == null) {
				return;
			}
			spec.getPaths().forEach((path, item) -> {
				var requestPath = PathContainer.parsePath(path);
				if (appPath.matches(requestPath) && !operatorPath.matches(requestPath)) {
					item.readOperationsMap().forEach((method, operation) -> {
						if (method != OPTIONS && !(method == GET && AppVersionGateFilter.BOOTSTRAP_PATH.equals(path))) {
							documentGate(operation);
						}
					});
				}
			});
		};
	}

	private static void documentGate(Operation operation) {
		addHeader(operation, AppVersionGateFilter.PLATFORM_HEADER,
				"설치된 앱의 플랫폼입니다. 대소문자를 구분하며 한 번만 보냅니다. 버전보다 먼저 검사합니다.",
				new StringSchema()._enum(List.of("ANDROID", "IOS")));
		var versionSchema = new StringSchema();
		versionSchema.setPattern("^[0-9]+\\.[0-9]+\\.[0-9]+$");
		addHeader(operation, AppVersionGateFilter.VERSION_HEADER,
				"설치 버전입니다. major.minor.patch 형식의 0 이상 2147483647 이하 정수 성분을 사용하며 한 번만 보냅니다.",
				versionSchema);
		var responses = operation.getResponses();
		if (responses == null) {
			responses = new ApiResponses();
			operation.setResponses(responses);
		}
		var badRequest = responses.computeIfAbsent("400", code -> new ApiResponse().description("요청 값이 올바르지 않습니다."));
		appendError(badRequest, "플랫폼 헤더가 누락·중복됐거나 형식이 올바르지 않습니다. (%s)\n"
				.formatted(AppErrorCode.INVALID_APP_PLATFORM.code())
				+ "버전 헤더가 누락·중복됐거나 형식이 올바르지 않습니다. (%s)"
						.formatted(AppErrorCode.INVALID_VERSION.code()));
		documentError(responses, AppErrorCode.APP_UPDATE_REQUIRED,
				"앱이 최소 지원 버전보다 낮습니다. 업데이트 정보는 공개 앱 부트스트랩에서 조회합니다.");
		documentError(responses, AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE,
				"앱 버전 정책을 조회할 수 없습니다. 잠시 후 다시 시도합니다.");
	}

	private static void addHeader(Operation operation, String name, String description, StringSchema schema) {
		if (operation.getParameters() == null || operation.getParameters().stream()
				.noneMatch(parameter -> "header".equals(parameter.getIn())
						&& name.equalsIgnoreCase(parameter.getName()))) {
			operation.addParametersItem(
					new HeaderParameter().name(name).description(description).required(true).schema(schema));
		}
	}

	private static void documentError(ApiResponses responses, AppErrorCode code, String description) {
		var response = responses.computeIfAbsent(Integer.toString(code.httpStatus().value()), key -> new ApiResponse());
		appendError(response, "%s (%s)".formatted(description, code.code()));
	}

	private static void appendError(ApiResponse response, String description) {
		String previous = response.getDescription();
		response.setDescription(previous == null || previous.isBlank() ? description : previous + "\n\n" + description);
		if (response.getContent() == null) {
			response.setContent(new Content());
		}
		response.getContent().putIfAbsent(MediaType.APPLICATION_JSON_VALUE,
				new io.swagger.v3.oas.models.media.MediaType().schema(new Schema<>().$ref(ERROR_SCHEMA)));
	}
}
