/**
 * Created at: 2026-08-07T22:20:16+09:00
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-009
 * Source scenario: TEST-PLAN-GH-82-OPENAPI-SPEC-INT-001 through INT-004,
 * TEST-PLAN-GH-121-ACTIVE-USER-PRESENCE-API-INT-011 (added 2026-08-14T00:51:11+09:00),
 * TEST-PLAN-GH-122-DIRECTION-PREVIEW-SUBMISSION-API-INT-019 (added 2026-08-14T12:27:28+09:00),
 * TEST-PLAN-GH-178-NOTIFICATION-PREFERENCES-INT-012 (added 2026-08-21T21:25:00+09:00),
 * TEST-PLAN-GH-179-PUSH-DELIVERY-INT-018 (added 2026-08-25T00:17:40+09:00),
 * TEST-PLAN-GH-300-FEED-MEDIA-VIEW-URL-INT-008 (added 2026-10-02T17:07:28+09:00,
 * 상세 card 확장 2026-10-02T17:33:49+09:00),
 * TEST-PLAN-GH-315-AUTH-NICKNAME-RATE-LIMIT-INT-012 (added 2026-10-06T14:26:52+09:00)
 * Extended at: 2026-11-21T08:52:10Z
 * Source scenario: TEST-PLAN-GH-365-PUSH-FID-PROVIDER-INT-007
 * Source scenario: TEST-PLAN-GH-381-LOCATION-CONSENT-INT-013
 * Extended at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-INT-013
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-010 (added 2026-12-08T21:53:21+09:00)
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-006
 * Source scenario: TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-004 (added 2026-12-24T21:03:58+09:00)
 * Source scenario: TEST-PLAN-GH-479-APP-VERSION-GATE-INT-015 (added 2027-01-02T15:05:38+09:00)
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-007 (added 2027-01-02T05:55:14Z)
 * Source scenario: TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-004 (added 2027-01-02T17:30:02+09:00)
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-014
 * Source scenario: TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-005 (added 2027-01-02T23:26:25+09:00)
 */
package com.dnd.qello;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// OpenAPI 스펙을 저장소 산출물로 고정한다.
//
// 이 테스트는 검증과 생성을 함께 한다. springdoc이 만든 스펙을 docs/api/openapi.json으로
// 쓰고, CI는 재생성 결과가 커밋된 파일과 다르면 실패시킨다. 컨트롤러만 바꾸고 문서를
// 갱신하지 않은 변경을 그 지점에서 막는다. 근거는 docs/api-response.md에 있다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiSpecificationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Path SPECIFICATION_PATH = Path.of("docs", "api", "openapi.json");
	private static final List<String> NOTIFICATION_TYPES = List.of(
			"ANSWER_RECEIVED", "ANSWER_REACTED", "DIRECTION_POST_RECEIVED", "REPORT_RESOLVED",
			"QUESTION_PROPOSAL_REVIEWED", "QUESTION_RECOMMENDED", "ANSWER_REJECTED");

	// 스펙 예시나 스키마 이름에 실제 비밀값이 새어 나오는지 본다. springdoc은 필드
	// 이름만 노출하지만, 누군가 @Schema(example = ...)에 실제 값을 적으면 여기서 걸린다.
	private static final String[] FORBIDDEN_FRAGMENTS = {
			"BEGIN PRIVATE KEY",
			"eyJhbGciOi"
	};

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	@DisplayName("springdoc이 만든 스펙을 결정적 형식으로 저장소 산출물에 기록한다")
	void writesSpecificationArtifact() throws Exception {
		String generated = canonicalize(fetchSpecification());

		Files.createDirectories(SPECIFICATION_PATH.getParent());
		Files.writeString(SPECIFICATION_PATH, generated, StandardCharsets.UTF_8);

		assertThat(Files.readString(SPECIFICATION_PATH, StandardCharsets.UTF_8))
				.isEqualTo(generated);
	}

	@Test
	@DisplayName("같은 컨텍스트에서 두 번 생성해도 스펙이 바이트 단위로 같다")
	void generationIsDeterministic() throws Exception {
		String first = canonicalize(fetchSpecification());
		String second = canonicalize(fetchSpecification());

		// 순서가 흔들리면 CI의 diff 검사가 거짓 실패를 낸다.
		assertThat(second).isEqualTo(first);
	}

	@Test
	@DisplayName("INT-015: 앱 API operation만 필수 버전 헤더와 공통 400·426·503을 선언한다")
	void documentsVersionGateAcrossAppOperations() throws Exception {
		JsonNode spec = objectMapper.readTree(fetchSpecification());
		var paths = spec.path("paths").fields();
		while (paths.hasNext()) {
			var path = paths.next();
			var operations = path.getValue().fields();
			while (operations.hasNext()) {
				var operation = operations.next();
				if (Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace")
						.contains(operation.getKey())) {
					assertVersionGateDocumentation(path.getKey(), operation.getKey(), operation.getValue());
				}
			}
		}
		assertVersionGatePreservesExistingDocumentation(spec);
	}

	private void assertVersionGateDocumentation(String path, String method, JsonNode operation) {
		String label = method + " " + path;
		var headers = operation.path("parameters").valueStream()
				.filter(parameter -> parameter.path("in").asText().equals("header")).toList();
		var versionHeaders = headers.stream().filter(header -> Set.of("X-App-Platform", "X-App-Version")
				.contains(header.path("name").asText())).toList();
		if (!path.startsWith("/api/") || path.equals("/api/v1/operator") || path.startsWith("/api/v1/operator/")
				|| method.equals("options") || (method.equals("get") && path.equals("/api/v1/app/bootstrap"))) {
			assertThat(versionHeaders).as(label).isEmpty();
			assertThat(operation.at("/responses/426").isMissingNode()).as(label).isTrue();
			assertThat(operation.at("/responses/400/description").asText()).as(label).doesNotContain("APP-VAL-004");
			return;
		}
		assertThat(versionHeaders).as(label).extracting(h -> h.path("name").asText())
				.containsExactlyInAnyOrder("X-App-Platform", "X-App-Version");
		var platform = headerNamed(versionHeaders, "X-App-Platform");
		var version = headerNamed(versionHeaders, "X-App-Version");
		assertThat(platform.path("required").asBoolean() && version.path("required").asBoolean()).as(label).isTrue();
		assertThat(platform.at("/schema/enum").valueStream().map(JsonNode::asText))
				.containsExactlyInAnyOrder("ANDROID", "IOS");
		assertThat(platform.path("description").asText()).contains("한 번", "먼저");
		assertThat(version.path("description").asText()).contains("한 번", "2147483647");
		assertThat("1.10.0").matches(version.at("/schema/pattern").asText());
		assertThat("1.10").doesNotMatch(version.at("/schema/pattern").asText());
		assertGateResponse(operation, "400", "APP-VAL-004", "APP-VAL-001");
		assertGateResponse(operation, "426", "APP-APP-001");
		assertGateResponse(operation, "503", "APP-INFRA-001");
	}

	private void assertVersionGatePreservesExistingDocumentation(JsonNode spec) {
		var signup = operation(spec, "/api/v1/auth/devices", "post");
		assertThat(signup.path("security").isEmpty()).isTrue();
		assertThat(operation(spec, "/api/v1/auth/token", "post").path("security").isEmpty()).isTrue();
		assertThat(signup.at("/responses/400/description").asText()).contains("AUT-VAL-009", "AUT-VAL-007");
		assertThat(operation(spec, "/api/v1/media-assets/{mediaId}/confirm", "post")
				.at("/responses/503/description").asText()).contains("이미지 저장소");
		var posts = operation(spec, "/api/v1/direction/posts", "post");
		assertThat(posts.at("/security/0/appAccessToken").isArray()).isTrue();
		assertThat(posts.at("/responses/202").isMissingNode()).isFalse();
		assertThat(headerNamed(posts.path("parameters").valueStream().toList(), "Idempotency-Key")
				.path("required").asBoolean()).isTrue();
		var bootstrap = operation(spec, "/api/v1/app/bootstrap", "get");
		assertThat(headerNamed(bootstrap.path("parameters").valueStream().toList(), "platform").path("in").asText())
				.isEqualTo("query");
		assertThat(bootstrap.at("/responses/400").isMissingNode() || bootstrap.at("/responses/503").isMissingNode())
				.isFalse();
	}

	private static JsonNode headerNamed(List<JsonNode> parameters, String name) {
		return parameters.stream().filter(parameter -> parameter.path("name").asText().equals(name))
				.findFirst().orElseThrow();
	}

	private static void assertGateResponse(JsonNode operation, String code, String... errorCodes) {
		var response = operation.path("responses").path(code);
		assertThat(response.path("description").asText()).contains(errorCodes);
		assertThat(response.at("/content/application~1json/schema/$ref").asText())
				.isEqualTo("#/components/schemas/ApiErrorResponse");
	}

	@Test
	@DisplayName("INT-004: 이의제기 접수의 403·404 사유를 구별하고 접수·조회 계약을 유지한다")
	void documentsAppealFilingEligibility() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		String path = "/api/v1/filtering/appeals";
		var filing = operation(specification, path, "post");
		assertGateResponse(filing, "403", "FLT-APP-002", "FLT-DOM-015");
		assertGateResponse(filing, "404", "FLT-APP-001", "FLT-DOM-017");
		assertThat(filing.at("/security/0/appAccessToken").isArray()).isTrue();
		assertThat(filing.path("responses").properties()).extracting(Map.Entry::getKey)
				.contains("201", "400", "401", "409");

		var listing = operation(specification, path, "get");
		assertThat(listing.at("/security/0/appAccessToken").isArray()).isTrue();
		assertThat(listing.path("responses").properties()).extracting(Map.Entry::getKey)
				.contains("200", "401").doesNotContain("403", "404");
	}

	@Test
	@DisplayName("INT-009: 공개 가입 스펙은 필수 약관 3건, 종류, 길이 제한과 실제 오류 코드를 선언한다")
	void documentsSignupTermsContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode signup = operation(specification, "/api/v1/auth/devices", "post");
		assertThat(signup.path("security").isEmpty()).isTrue();
		JsonNode responses = signup.path("responses");
		assertThat(responses.path("400").path("description").asText())
				.contains("AUT-VAL-007", "AUT-VAL-008", "AUT-APP-014", "CMN-VAL-001");
		assertThat(responses.path("503").path("description").asText()).contains("AUT-APP-015");
		JsonNode schemas = specification.path("components").path("schemas");
		JsonNode registration = schemas.path("DeviceRegistrationRequest");
		assertThat(registration.path("required").valueStream().map(JsonNode::asText)).contains("agreements");
		JsonNode agreements = registration.path("properties").path("agreements");
		assertThat(agreements.path("type").asText()).isEqualTo("array");
		assertThat(agreements.path("minItems").asInt()).isEqualTo(3);
		assertThat(agreements.path("maxItems").asInt()).isEqualTo(3);
		JsonNode item = schemas.path("TermsAgreement");
		assertThat(item.path("required").valueStream().map(JsonNode::asText)).containsExactlyInAnyOrder("termsType",
				"termsVersion");
		JsonNode termsType = item.path("properties").path("termsType").path("enum");
		assertThat(termsType.valueStream().map(JsonNode::asText)).containsExactlyInAnyOrder("SERVICE", "PRIVACY",
				"LOCATION");
		JsonNode version = item.path("properties").path("termsVersion");
		assertThat(version.path("minLength").asInt()).isEqualTo(1);
		assertThat(version.path("maxLength").asInt()).isEqualTo(100);
	}

	@Test
	@DisplayName("공개 가입 스펙은 만 14세 이상 확인을 필수 boolean으로 선언하고 400 오류 코드를 설명한다")
	void documentsSignupAgeConfirmation() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode signup = operation(specification, "/api/v1/auth/devices", "post");
		JsonNode registration = specification.at("/components/schemas/DeviceRegistrationRequest");

		assertThat(registration.path("required").valueStream().map(JsonNode::asText))
				.contains("ageOver14Confirmed");
		assertThat(registration.at("/properties/ageOver14Confirmed/type").asText()).isEqualTo("boolean");
		assertThat(signup.at("/responses/400/description").asText()).contains("AUT-VAL-009");
	}

	@Test
	@DisplayName("스펙에 백오피스 세션과 앱 토큰 인증 방식이 모두 선언된다")
	void declaresBothSecuritySchemes() throws Exception {
		String specification = fetchSpecification();

		assertThat(specification).contains("operatorSession");
		assertThat(specification).contains("appAccessToken");
	}

	@Test
	@DisplayName("스펙에 비밀값이 예시로 노출되지 않는다")
	void neverExposesSecretValues() throws Exception {
		String specification = fetchSpecification();

		assertThat(specification).doesNotContain(FORBIDDEN_FRAGMENTS);
	}

	@Test
	@DisplayName("INT-010: 앱 시작 명세에 익명 GET·nullable 키가 있고 다른 공지 작업에는 운영자 인증이 있다")
	void documentsAppStartupContract() throws Exception {
		JsonNode spec = objectMapper.readTree(fetchSpecification());
		JsonNode bootstrap = operation(spec, "/api/v1/app/bootstrap", "get");
		assertThat(bootstrap.path("security").isEmpty()).isTrue();
		assertThat(operation(spec, "/api/v1/app/bootstrap", "post").isMissingNode()).isTrue();
		assertThat(operation(spec, "/api/v1/notices", "get").isMissingNode()).isTrue();
		assertThat(bootstrap.at("/parameters/0/name").asText()).isEqualTo("platform");
		assertThat(bootstrap.at("/parameters/0/required").asBoolean()).isTrue();
		assertThat(bootstrap.at("/responses").fieldNames()).toIterable().contains("200", "400", "500", "503");
		assertThat(bootstrap.at("/responses/503/description").asText()).contains("APP-INFRA-001", "다시 시도");
		assertThat(bootstrap.at("/responses/503/content/application~1json/schema/$ref").asText())
				.endsWith("/ApiErrorResponse");
		JsonNode envelope = resolveSchema(spec, bootstrap.at("/responses/200/content/application~1json/schema"));
		JsonNode data = resolveSchema(spec, envelope.at("/properties/data"));
		assertThat(fieldNames(data)).containsExactlyInAnyOrder("versionPolicy", "notices", "termsVersions", "terms");
		assertThat(data.at("/required").toString()).contains("versionPolicy", "notices", "termsVersions");
		JsonNode policy = data.at("/properties/versionPolicy");
		assertThat(policy.has("$ref")).isFalse();
		assertThat(policy.at("/anyOf/0/$ref").asText()).endsWith("/VersionPolicyResponse");
		assertThat(policy.at("/anyOf/1/type").asText()).isEqualTo("null");
		assertThat(bootstrap.at("/responses/400/content/application~1json/schema/$ref").asText())
				.endsWith("/ApiErrorResponse");
		JsonNode terms = resolveSchema(spec, data.at("/properties/termsVersions"));
		assertThat(fieldNames(terms)).containsExactlyInAnyOrder("SERVICE", "PRIVACY", "LOCATION");
		terms.path("properties").forEach(schema -> assertThat(allowsNull(schema)).isTrue());
		assertOperatorAppContract(spec);
	}

	@Test
	@DisplayName("INT-006: bootstrap 명세는 필수 약관 상세와 약관별 null 및 URL null을 문서화한다")
	void documentsBootstrapTermsDetails() throws Exception {
		JsonNode spec = objectMapper.readTree(fetchSpecification());
		JsonNode bootstrap = operation(spec, "/api/v1/app/bootstrap", "get");
		JsonNode envelope = resolveSchema(spec, bootstrap.at("/responses/200/content/application~1json/schema"));
		JsonNode data = resolveSchema(spec, envelope.at("/properties/data"));
		assertThat(requiredFields(data)).contains("terms");
		JsonNode terms = resolveSchema(spec, data.at("/properties/terms"));
		assertThat(fieldNames(terms)).containsExactlyInAnyOrder("SERVICE", "PRIVACY", "LOCATION");
		assertThat(requiredFields(terms)).containsExactlyInAnyOrder("SERVICE", "PRIVACY", "LOCATION");
		for (String field : List.of("SERVICE", "PRIVACY", "LOCATION")) {
			JsonNode revision = resolveSchema(spec, terms.at("/properties/" + field));
			assertThat(allowsNull(revision)).as(field).isTrue();
			assertThat(fieldNames(revision)).containsExactlyInAnyOrder("version", "effectiveAt", "url");
			assertThat(requiredFields(revision)).containsExactlyInAnyOrder("version", "effectiveAt", "url");
			assertThat(revision.at("/properties/effectiveAt/format").asText()).isEqualTo("date-time");
			assertThat(allowsNull(revision.at("/properties/url"))).isTrue();
		}
	}

	private void assertOperatorAppContract(JsonNode spec) {
		String policies = "/api/v1/operator/app/version-policies";
		String notices = "/api/v1/operator/notices";
		for (JsonNode entry : List.of(operation(spec, policies, "get"),
				operation(spec, policies + "/{platform}", "put"),
				operation(spec, notices, "get"), operation(spec, notices, "post"),
				operation(spec, notices + "/{noticeId}", "put"),
				operation(spec, notices + "/{noticeId}/deactivate", "post"))) {
			assertThat(entry.at("/security/0/operatorSession").isArray()).isTrue();
			assertThat(entry.path("responses").fieldNames()).toIterable().contains("401", "403", "500");
		}
		JsonNode put = operation(spec, policies + "/{platform}", "put");
		JsonNode policyRequest = resolveSchema(spec, put.at("/requestBody/content/application~1json/schema"));
		assertThat(fieldNames(policyRequest)).containsExactlyInAnyOrder("minimumSupportedVersion", "latestVersion",
				"storeUrl");
		assertThat(policyRequest.at("/properties/minimumSupportedVersion").toString()).contains("string");
		for (String field : List.of("minimumSupportedVersion", "latestVersion")) {
			assertThat(policyRequest.at("/properties/" + field + "/description").asText())
					.contains("0..2147483647", "선행 0", "정규화");
		}
		JsonNode create = operation(spec, notices, "post");
		JsonNode update = operation(spec, notices + "/{noticeId}", "put");
		assertThat(create.path("responses").fieldNames()).toIterable().contains("201", "400");
		assertThat(update.path("responses").fieldNames()).toIterable()
				.contains("200", "400", "404");
		for (JsonNode operation : List.of(create, update)) {
			assertThat(operation.at("/responses/400/description").asText())
					.contains("JSON", "CMN-VAL-001", "도메인", "APP-VAL-003");
		}
	}

	private static boolean allowsNull(JsonNode schema) {
		return schema.path("nullable").asBoolean()
				|| schema.path("type").toString().contains("\"null\"")
				|| schema.path("oneOf").toString().contains("\"null\"")
				|| schema.path("anyOf").toString().contains("\"null\"");
	}

	@Test
	@DisplayName("presence PUT은 앱 토큰과 승인된 요청·응답 privacy 계약을 문서화한다")
	void documentsActiveUserPresenceContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode operation = specification.at("/paths/~1api~1v1~1direction~1presence/put");

		assertThat(operation.isMissingNode()).isFalse();
		assertThat(operation.at("/security/0/appAccessToken").isArray()).isTrue();
		assertThat(fieldNames(resolveSchema(specification,
				operation.at("/requestBody/content/application~1json/schema"))))
				.containsExactlyInAnyOrder("latitude", "longitude", "accuracyMeters", "receiveAllowed", "observedAt");
		assertThat(operation.at("/responses").fieldNames()).toIterable()
				.contains("200", "400", "401", "403", "404", "500");

		JsonNode successEnvelope = resolveSchema(specification,
				operation.at("/responses/200/content/application~1json/schema"));
		JsonNode responseData = resolveSchema(specification, successEnvelope.at("/properties/data"));
		assertThat(fieldNames(responseData)).containsExactly("applied");
	}

	@Test
	@DisplayName("위치 동의 세 API는 본인 인증과 현재 상태 응답, 버전 충돌 및 위치 차단 오류를 문서화한다")
	void documentsLocationConsentContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode consent = operation(specification, "/api/v1/location-consents", "post");
		JsonNode withdrawal = operation(specification, "/api/v1/location-consents/withdrawals", "post");
		JsonNode current = operation(specification, "/api/v1/location-consents/current", "get");

		for (JsonNode operation : List.of(consent, withdrawal, current)) {
			assertThat(operation.isMissingNode()).isFalse();
			assertAppAuthentication(operation);
			assertResponses(operation, "200", "401", "403", "404", "500");
			JsonNode envelope = resolveSchema(specification,
					operation.at("/responses/200/content/application~1json/schema"));
			JsonNode data = resolveSchema(specification, envelope.at("/properties/data"));
			assertThat(fieldNames(data)).containsExactlyInAnyOrder("currentTermsVersion", "consented",
					"lastAction", "lastTermsVersion", "recordedAt");
			assertThat(data.at("/properties/consented/type").asText()).isEqualTo("boolean");
			assertThat(data.at("/properties/recordedAt/format").asText()).isEqualTo("date-time");
			assertNoPrivateFields(operation);
		}
		assertResponses(consent, "400", "409");
		JsonNode request = resolveSchema(specification,
				consent.at("/requestBody/content/application~1json/schema"));
		assertThat(fieldNames(request)).containsExactly("termsVersion");
		assertThat(requiredFields(request)).containsExactly("termsVersion");
		assertThat(withdrawal.has("requestBody")).isFalse();
		for (JsonNode operation : List.of(
				operation(specification, "/api/v1/direction/presence", "put"),
				operation(specification, "/api/v1/direction/preview", "get"),
				operation(specification, "/api/v1/direction/posts", "post"))) {
			assertResponses(operation, "403", "503");
		}
	}

	@Test
	@DisplayName("direction preview는 앱 인증·200 응답·구간별 count와 privacy 계약을 문서화한다")
	void documentsDirectionPreviewContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode operation = operation(specification, "/api/v1/direction/preview", "get");

		assertThat(operation.isMissingNode()).isFalse();
		assertAppAuthentication(operation);
		assertResponses(operation, "200", "400", "401", "409", "500");

		JsonNode successEnvelope = resolveSchema(specification,
				operation.at("/responses/200/content/application~1json/schema"));
		JsonNode responseData = resolveSchema(specification, successEnvelope.at("/properties/data"));
		assertThat(fieldNames(responseData)).containsExactlyInAnyOrder("schemeId", "schemeCode", "schemeVersion",
				"segments");
		JsonNode segmentSchema = resolveSchema(specification,
				responseData.at("/properties/segments/items"));
		assertThat(fieldNames(segmentSchema)).containsExactlyInAnyOrder("segmentKey", "displayName", "sortOrder",
				"count");
		assertNoPrivateFields(operation);
	}

	@Test
	@DisplayName("direction post 제출은 Idempotency-Key·앱 인증·202 응답과 비동기 privacy 계약을 문서화한다")
	void documentsDirectionPostSubmissionContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode operation = operation(specification, "/api/v1/direction/posts", "post");

		assertThat(operation.isMissingNode()).isFalse();
		assertAppAuthentication(operation);
		assertThat(operation.at("/parameters").findValuesAsText("name"))
				.contains("Idempotency-Key");
		assertResponses(operation, "202", "400", "401", "403", "404", "409", "500");

		JsonNode request = resolveSchema(specification,
				operation.at("/requestBody/content/application~1json/schema"));
		assertThat(fieldNames(request)).containsExactlyInAnyOrder(
				"approvedQuestionId", "schemeId", "segmentKey", "bodyText", "mediaIds");
		JsonNode successEnvelope = resolveSchema(specification,
				operation.at("/responses/202/content/application~1json/schema"));
		JsonNode responseData = resolveSchema(specification, successEnvelope.at("/properties/data"));
		assertThat(fieldNames(responseData)).containsExactlyInAnyOrder(
				"postId", "submissionStatus", "submittedAt", "expiresAt");
		assertNoPrivateFields(operation);
	}

	@Test
	@DisplayName("media upload 예약은 앱 인증·201 응답·presigned URL만 문서화한다")
	void documentsMediaUploadContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode operation = operation(specification, "/api/v1/media-assets/upload-requests", "post");

		assertThat(operation.isMissingNode()).isFalse();
		assertAppAuthentication(operation);
		assertResponses(operation, "201", "400", "401", "500");

		JsonNode request = resolveSchema(specification,
				operation.at("/requestBody/content/application~1json/schema"));
		assertThat(fieldNames(request)).containsExactlyInAnyOrder("contentType", "byteSize", "checksum");
		JsonNode successEnvelope = resolveSchema(specification,
				operation.at("/responses/201/content/application~1json/schema"));
		JsonNode responseData = resolveSchema(specification, successEnvelope.at("/properties/data"));
		assertThat(fieldNames(responseData)).containsExactlyInAnyOrder(
				"mediaId", "uploadUrl", "contentType", "expiresAt");
		assertThat(responseData.at("/properties/uploadUrl").path("type").asText()).isEqualTo("string");
		assertThat(fieldNames(responseData)).doesNotContain("storageKey", "userId", "latitude", "longitude");
	}

	@Test
	@DisplayName("media confirm은 앱 인증·200 응답과 storage 정보 비노출 계약을 문서화한다")
	void documentsMediaConfirmContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode operation = operation(specification, "/api/v1/media-assets/{mediaId}/confirm", "post");

		assertThat(operation.isMissingNode()).isFalse();
		assertAppAuthentication(operation);
		assertResponses(operation, "200", "400", "401", "404", "500", "503");
		assertThat(operation.at("/parameters").findValuesAsText("name")).contains("mediaId");

		JsonNode successEnvelope = resolveSchema(specification,
				operation.at("/responses/200/content/application~1json/schema"));
		JsonNode responseData = resolveSchema(specification, successEnvelope.at("/properties/data"));
		assertThat(fieldNames(responseData)).containsExactlyInAnyOrder("mediaId", "status");
		assertNoPrivateFields(operation);
	}

	@Test
	@DisplayName("INT-008: 세 feed 목록 카드와 두 상세 card는 mediaIds 대신 mediaId·url·expiresAt만 담은 media를 문서화한다")
	void documentsFeedListingMediaContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());

		assertListingMedia(specification, "/api/v1/direction/inbox", "cards");
		assertListingMedia(specification, "/api/v1/direction/posts", "cards");
		assertListingMedia(specification, "/api/v1/direction/posts/{postId}/answers", "answers");
		assertDetailMedia(specification, "/api/v1/direction/inbox/{postRecipientId}");
		assertDetailMedia(specification, "/api/v1/direction/posts/{postId}");
	}

	private void assertDetailMedia(JsonNode specification, String path) {
		JsonNode operation = operation(specification, path, "get");
		JsonNode envelope = resolveSchema(specification,
				operation.at("/responses/200/content/application~1json/schema"));
		JsonNode data = resolveSchema(specification, envelope.at("/properties/data"));
		JsonNode card = resolveSchema(specification, data.at("/properties/card"));
		assertMediaSchema(specification, card, path);
		assertNoPrivateFields(operation);
	}

	private void assertListingMedia(JsonNode specification, String path, String itemsField) {
		JsonNode operation = operation(specification, path, "get");
		JsonNode envelope = resolveSchema(specification,
				operation.at("/responses/200/content/application~1json/schema"));
		JsonNode data = resolveSchema(specification, envelope.at("/properties/data"));
		JsonNode item = resolveSchema(specification, data.at("/properties/" + itemsField + "/items"));
		assertMediaSchema(specification, item, path);
		assertNoPrivateFields(operation);
	}

	private void assertMediaSchema(JsonNode specification, JsonNode card, String path) {
		assertThat(fieldNames(card)).as(path).contains("media").doesNotContain("mediaIds");
		JsonNode media = resolveSchema(specification, card.at("/properties/media/items"));
		assertThat(fieldNames(media)).as(path).containsExactlyInAnyOrder("mediaId", "url", "expiresAt");
	}

	@Test
	@DisplayName("수신 상세의 nullable myAnswer는 공개 상태 3종과 조회용 사진만 문서화한다")
	void documentsOwnAnswerOnInboxDetail() throws Exception {
		JsonNode spec = objectMapper.readTree(fetchSpecification());
		String path = "/api/v1/direction/inbox/{postRecipientId}";
		JsonNode detail = responseData(spec, operation(spec, path, "get"));
		assertThat(fieldNames(detail)).contains("card", "openedAt", "skipRequestedAt", "myAnswer");
		assertThat(fieldNames(resolveSchema(spec, detail.at("/properties/card")))).doesNotContain("myAnswer");
		JsonNode answer = nullableValueSchema(spec, detail.at("/properties/myAnswer"));
		assertThat(fieldNames(answer)).containsExactlyInAnyOrder("answerId", "bodyText", "media", "submittedAt",
				"status");
		assertThat(enumValues(resolveSchema(spec, answer.at("/properties/status"))))
				.containsExactlyInAnyOrder("UNDER_REVIEW", "PUBLISHED", "REJECTED");
		assertMediaSchema(spec, answer, path);
	}

	@Test
	@DisplayName("nullable postRecipientId는 알림 대상 응답 최상위에만 있고 목록과 대상 요약에는 없다")
	void documentsRecipientIdOnlyOnNotificationTarget() throws Exception {
		JsonNode spec = objectMapper.readTree(fetchSpecification());
		JsonNode target = responseData(spec, operation(spec, "/api/v1/notifications/{notificationId}/target", "get"));
		JsonNode recipient = nullableValueSchema(spec, target.at("/properties/postRecipientId"));
		assertThat(recipient.path("format").asText()).isEqualTo("int64");
		assertThat(fieldNames(resolveSchema(spec, target.at("/properties/target"))))
				.containsExactlyInAnyOrder("kind", "id", "state");
		JsonNode listing = responseData(spec, operation(spec, "/api/v1/notifications", "get"));
		JsonNode card = resolveSchema(spec, listing.at("/properties/notifications/items"));
		assertThat(fieldNames(card)).contains("target").doesNotContain("postRecipientId");
		assertThat(fieldNames(resolveSchema(spec, card.at("/properties/target"))))
				.containsExactlyInAnyOrder("kind", "id", "state");
		assertThat(enumValues(card.at("/properties/type"))).containsExactlyElementsOf(NOTIFICATION_TYPES);
	}

	private JsonNode responseData(JsonNode spec, JsonNode operation) {
		JsonNode envelope = resolveSchema(spec, operation.at("/responses/200/content/application~1json/schema"));
		return resolveSchema(spec, envelope.at("/properties/data"));
	}

	private JsonNode nullableValueSchema(JsonNode spec, JsonNode property) {
		JsonNode resolved = resolveSchema(spec, property);
		assertThat(allowsNull(property) || allowsNull(resolved)).as("nullable property: %s", property).isTrue();
		for (String composition : List.of("oneOf", "anyOf", "allOf")) {
			for (JsonNode variant : property.path(composition)) {
				if (!"null".equals(variant.path("type").asText())) {
					return resolveSchema(spec, variant);
				}
			}
		}
		return resolved;
	}

	@Test
	@DisplayName("notification preference GET·PUT은 본인 전용 snapshot 계약과 7종 enum을 문서화한다")
	void documentsNotificationPreferenceContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode getOperation = operation(specification, "/api/v1/notifications/preferences", "get");
		JsonNode putOperation = operation(specification, "/api/v1/notifications/preferences", "put");
		assertNotificationPreferenceRead(specification, getOperation);
		assertNotificationPreferenceWrite(specification, putOperation);
		assertNoPrivateFields(getOperation);
		assertNoPrivateFields(putOperation);
	}

	private void assertNotificationPreferenceRead(JsonNode specification, JsonNode getOperation) {
		assertThat(getOperation.isMissingNode()).isFalse();
		assertAppAuthentication(getOperation);
		assertResponses(getOperation, "200", "401", "403", "404");

		JsonNode getSuccessEnvelope = resolveSchema(specification,
				getOperation.at("/responses/200/content/application~1json/schema"));
		JsonNode getResponseData = resolveSchema(specification, getSuccessEnvelope.at("/properties/data"));
		assertThat(fieldNames(getResponseData))
				.containsExactlyInAnyOrder("pushEnabled", "quietHours", "preferences", "inboxRecordingPolicy");
		assertThat(enumValues(getResponseData.at("/properties/inboxRecordingPolicy")))
				.containsExactly("ALWAYS_RECORD");
		JsonNode responsePreferenceItemSchema = resolveSchema(specification,
				getResponseData.at("/properties/preferences/items"));
		assertThat(enumValues(responsePreferenceItemSchema.at("/properties/type")))
				.containsExactlyElementsOf(NOTIFICATION_TYPES);
	}

	private void assertNotificationPreferenceWrite(JsonNode specification, JsonNode putOperation) {
		assertThat(putOperation.isMissingNode()).isFalse();
		assertAppAuthentication(putOperation);
		assertResponses(putOperation, "200", "400", "401", "403", "404");

		JsonNode requestSchema = resolveSchema(specification,
				putOperation.at("/requestBody/content/application~1json/schema"));
		assertThat(fieldNames(requestSchema))
				.containsExactlyInAnyOrder("pushEnabled", "quietHours", "preferences");
		assertThat(requiredFields(requestSchema)).containsExactlyInAnyOrder("pushEnabled", "preferences");

		JsonNode quietHoursSchema = resolveSchema(specification, requestSchema.at("/properties/quietHours"));
		assertThat(fieldNames(quietHoursSchema)).containsExactlyInAnyOrder("start", "end", "zoneId");
		assertThat(requiredFields(quietHoursSchema)).containsExactlyInAnyOrder("start", "end", "zoneId");

		JsonNode preferenceItemSchema = resolveSchema(specification,
				requestSchema.at("/properties/preferences/items"));
		assertThat(fieldNames(preferenceItemSchema)).containsExactlyInAnyOrder("type", "enabled");
		assertThat(requiredFields(preferenceItemSchema)).containsExactlyInAnyOrder("type", "enabled");
		assertThat(enumValues(preferenceItemSchema.at("/properties/type")))
				.containsExactlyElementsOf(NOTIFICATION_TYPES);
		JsonNode putItem = resolveSchema(specification,
				responseData(specification, putOperation).at("/properties/preferences/items"));
		assertThat(enumValues(putItem.at("/properties/type"))).containsExactlyElementsOf(NOTIFICATION_TYPES);
		assertPreferenceExamples(putOperation.at("/requestBody/content/application~1json/examples"),
				"/value/preferences");
		assertPreferenceExamples(putOperation.at("/responses/200/content/application~1json/examples"),
				"/value/data/preferences");
	}

	private void assertPreferenceExamples(JsonNode examples, String pointer) {
		assertThat(examples.size()).as(pointer).isPositive();
		for (JsonNode example : examples) {
			List<String> types = new java.util.ArrayList<>();
			for (JsonNode preference : example.at(pointer)) {
				types.add(preference.path("type").asText());
				assertThat(preference.path("enabled").isBoolean()).isTrue();
			}
			assertThat(types).as(pointer).containsExactlyInAnyOrderElementsOf(NOTIFICATION_TYPES);
		}
	}

	@Test
	@DisplayName("INT-007: 기기 등록·해지는 platform과 fid만 필수로 받고 인증과 빈 204 응답을 문서화한다")
	void documentsPushDeviceNoContentResponsesWithoutSchema() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		for (String path : List.of("/api/v1/notifications/devices", "/api/v1/notifications/devices/revoke")) {
			JsonNode operation = operation(specification, path, "post");
			assertAppAuthentication(operation);
			assertThat(operation.at("/requestBody/required").asBoolean()).isTrue();
			JsonNode request = resolveSchema(specification,
					operation.at("/requestBody/content/application~1json/schema"));
			assertThat(fieldNames(request)).containsExactlyInAnyOrder("platform", "fid");
			assertThat(requiredFields(request)).containsExactlyInAnyOrder("platform", "fid");
			assertThat(request.at("/properties").has("token")).isFalse();
			assertThat(request.at("/properties/fid/type").asText()).isEqualTo("string");
			assertThat(enumValues(request.at("/properties/platform")))
					.containsExactlyInAnyOrder("ANDROID", "IOS");
			JsonNode response = operation.at("/responses/204");
			assertThat(response.isMissingNode()).isFalse();
			assertThat(response.has("content")).isFalse();
		}
	}

	@ParameterizedTest
	@DisplayName("INT-007: 계정 자격 오류가 문서화되어도 앱 인증과 기존 성공 응답은 유지된다")
	@CsvSource({
			"/api/v1/users/me/nickname, patch, 200, ACC-APP-005, ACC-APP-001",
			"/api/v1/me/profile/image, put, 200, ACC-APP-005, ACC-APP-001 ANS-DOM-007",
			"/api/v1/me/profile/image, delete, 200, ACC-APP-005, ACC-APP-001",
			"/api/v1/media-assets/upload-requests, post, 201, ANS-APP-006, ANS-APP-005",
			"/api/v1/media-assets/{mediaId}/confirm, post, 200, ANS-APP-006, ANS-APP-005 ANS-DOM-007",
			"/api/v1/notifications/devices, post, 204, NOT-APP-003, NOT-APP-001",
			"/api/v1/users/{userId}/blocks, post, 200, SAF-APP-007, SAF-APP-006",
			"/api/v1/users/{userId}/blocks, delete, 200, SAF-APP-007, SAF-APP-006 SAF-APP-001",
			"/api/v1/answers/{answerId}/reports, post, 201, SAF-APP-007, SAF-APP-006 SAF-APP-002",
			"/api/v1/direction-posts/{postId}/reports, post, 201, SAF-APP-007, SAF-APP-006 SAF-APP-002",
			"/api/v1/users/{userId}/reports, post, 201, SAF-APP-007, SAF-APP-006 SAF-APP-002"
	})
	void documentsWriteEligibilityErrors(String path, String method, String success, String forbidden, String notFound)
			throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode write = operation(specification, path, method);
		assertAppAuthentication(write);
		assertResponses(write, success, "403", "404");
		assertThat(write.at("/responses/403/description").asText()).contains(forbidden);
		assertThat(write.at("/responses/404/description").asText()).contains(notFound.split(" "));
		if (path.endsWith("/reports")) {
			assertResponses(write, "200", "409", "429");
		}
	}

	@Test
	@DisplayName("INT-007: 푸시 기기 해지 명세에는 계정 자격 제한을 추가하지 않는다")
	void keepsPushDeviceRevocationAvailable() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode revoke = operation(specification, "/api/v1/notifications/devices/revoke", "post");
		assertAppAuthentication(revoke);
		assertResponses(revoke, "204", "400", "401", "500");
		assertThat(revoke.at("/responses/403").isMissingNode()).isTrue();
		assertThat(revoke.at("/responses/404").isMissingNode()).isTrue();
	}

	@Test
	@DisplayName("#491 INT-005: 프로필 조회 명세는 유효하지 않은 토큰과 삭제 완료 오류를 구분한다")
	void documentsDeletedAccountProfileResponse() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode profile = operation(specification, "/api/v1/me/profile", "get");

		assertAppAuthentication(profile);
		assertResponses(profile, "200", "401", "404", "503");
		List<String> causes = profile.at("/responses/401/description").asText().lines().toList();
		assertThat(causes).anySatisfy(cause -> assertThat(cause).contains("토큰", "유효하지").doesNotContain("ACC-APP-006"));
		assertThat(causes).anySatisfy(cause -> assertThat(cause).contains("탈퇴", "ACC-APP-006"));
	}

	@Test
	@DisplayName("#315 INT-012: 기기 등록·토큰 재발급·운영자 로그인·닉네임 변경은 429 오류 응답을 문서화한다")
	void documentsRateLimitResponses() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		List<JsonNode> operations = List.of(
				operation(specification, "/api/v1/auth/devices", "post"),
				operation(specification, "/api/v1/auth/token", "post"),
				operation(specification, "/admin/login", "post"),
				operation(specification, "/api/v1/users/me/nickname", "patch"));

		for (JsonNode operation : operations) {
			assertThat(operation.isMissingNode()).isFalse();
			JsonNode tooManyRequests = operation.at("/responses/429");
			assertThat(tooManyRequests.isMissingNode()).isFalse();
			assertThat(tooManyRequests.at("/content/application~1json/schema/$ref").asText())
					.endsWith("/ApiErrorResponse");
		}
	}

	@Test
	@DisplayName("INT-013: 운영자 OTP 검증은 세션 인증·코드 요청·변경 필요 응답과 400·401·403·423을, 로그인 응답은 otpRequired를 문서화한다")
	void documentsOperatorOtpContract() throws Exception {
		JsonNode specification = objectMapper.readTree(fetchSpecification());
		JsonNode otp = operation(specification, "/admin/otp", "post");
		JsonNode login = operation(specification, "/admin/login", "post");

		assertThat(otp.isMissingNode()).isFalse();
		assertThat(otp.at("/security/0/operatorSession").isArray()).isTrue();
		assertResponses(otp, "200", "400", "401", "403", "423");
		assertThat(fieldNames(resolveSchema(specification,
				otp.at("/requestBody/content/application~1json/schema")))).containsExactly("code");
		JsonNode otpEnvelope = resolveSchema(specification, otp.at("/responses/200/content/application~1json/schema"));
		assertThat(fieldNames(resolveSchema(specification, otpEnvelope.at("/properties/data"))))
				.containsExactlyInAnyOrder("userId", "passwordChangeRequired");
		JsonNode loginEnvelope = resolveSchema(specification,
				login.at("/responses/200/content/application~1json/schema"));
		assertThat(fieldNames(resolveSchema(specification, loginEnvelope.at("/properties/data"))))
				.containsExactlyInAnyOrder("userId", "otpRequired");
		assertThat(otp.toString()).doesNotContain("\"example\"");
	}

	private JsonNode operation(JsonNode specification, String path, String method) {
		// RFC 6901에서 path key의 slash만 escape한다. `{mediaId}`는 JSON Pointer에서
		// 특별한 문자가 아니므로 그대로 둬야 springdoc 경로를 찾을 수 있다.
		return specification.at("/paths/" + path.replace("/", "~1")
				+ "/" + method);
	}

	private void assertAppAuthentication(JsonNode operation) {
		assertThat(operation.at("/security/0/appAccessToken").isArray()).isTrue();
	}

	private void assertResponses(JsonNode operation, String... responseCodes) {
		for (String responseCode : responseCodes) {
			JsonNode response = operation.at("/responses/" + responseCode);
			assertThat(response.isMissingNode())
					.as("missing response %s", responseCode)
					.isFalse();
			if (responseCode.startsWith("4") || responseCode.startsWith("5")) {
				assertThat(response.at("/content/application~1json/schema/$ref").asText())
						.as("error schema for response %s", responseCode)
						.isEqualTo("#/components/schemas/ApiErrorResponse");
			}
		}
	}

	private void assertNoPrivateFields(JsonNode operation) {
		String serialized = operation.toString();
		assertThat(serialized).doesNotContain(
				"\"userId\"", "\"latitude\"", "\"longitude\"", "\"recipientId\"",
				"\"recipients\"", "\"storageKey\"");
	}

	private String fetchSpecification() throws Exception {
		return mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
	}

	private JsonNode resolveSchema(JsonNode specification, JsonNode schema) {
		String reference = schema.path("$ref").asText();
		if (reference.isBlank()) {
			return schema;
		}
		String schemaName = reference.substring(reference.lastIndexOf('/') + 1);
		return specification.path("components").path("schemas").path(schemaName);
	}

	private Set<String> fieldNames(JsonNode schema) {
		Set<String> names = new java.util.LinkedHashSet<>();
		schema.path("properties").fieldNames().forEachRemaining(names::add);
		return names;
	}

	private Set<String> requiredFields(JsonNode schema) {
		Set<String> names = new java.util.LinkedHashSet<>();
		schema.path("required").forEach(node -> names.add(node.asText()));
		return names;
	}

	private List<String> enumValues(JsonNode schema) {
		List<String> values = new java.util.ArrayList<>();
		schema.path("enum").forEach(node -> values.add(node.asText()));
		return values;
	}

	/**
	 * JSON 객체의 키 순서와 들여쓰기, 개행을 고정한다. JSON 객체는 순서가 의미를 갖지 않으므로 정렬해도 스펙이 달라지지 않고, 배열
	 * 순서는 그대로 보존된다.
	 */
	private String canonicalize(String json) throws IOException {
		ObjectMapper canonicalMapper = JsonMapper.builder()
				.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
				.build();

		// Map으로 읽어야 ORDER_MAP_ENTRIES_BY_KEYS가 적용된다. JsonNode는 삽입 순서를 유지한다.
		Map<?, ?> tree = objectMapper.readValue(json, Map.class);
		return canonicalMapper.writer(prettyPrinter()).writeValueAsString(tree) + "\n";
	}

	/**
	 * 개행을 LF로 고정한다. Jackson 기본 들여쓰기는 OS 줄바꿈을 쓰므로 그대로 두면 같은 커밋에서도 플랫폼마다 산출물이 달라져 CI
	 * diff 검사가 거짓 실패한다.
	 */
	private DefaultPrettyPrinter prettyPrinter() {
		DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
		DefaultPrettyPrinter printer = new DefaultPrettyPrinter();
		printer.indentObjectsWith(indenter);
		printer.indentArraysWith(indenter);
		return printer;
	}

}
