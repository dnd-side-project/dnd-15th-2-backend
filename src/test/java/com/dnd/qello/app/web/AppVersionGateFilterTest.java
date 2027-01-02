/**
 * Created at: 2027-01-02T15:01:05+09:00
 * Source scenario: TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-001 through UNIT-006
 */
package com.dnd.qello.app.web;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.CannotCreateTransactionException;

import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.BootstrapSnapshot;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.error.ApiErrorResponseFactory;
import com.dnd.qello.common.web.ApiErrorResponseWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import static com.dnd.qello.auth.domain.DevicePlatform.ANDROID;
import static com.dnd.qello.auth.domain.DevicePlatform.IOS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.read.ListAppender;

class AppVersionGateFilterTest {

	private static final String PLATFORM = "X-App-Platform";
	private static final String VERSION = "X-App-Version";
	private static final String BOOTSTRAP = "/api/v1/app/bootstrap";
	private static final String PATH = "/api/v1/direction/inbox";
	private static final String INTERNAL = "internal-detail-marker";
	private static final Instant NOW = Instant.parse("2027-01-02T06:01:05Z");

	private final BootstrapCache cache = mock(BootstrapCache.class);
	private final FilterChain chain = mock(FilterChain.class);
	private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
	private final AppVersionGateFilter filter = new AppVersionGateFilter(cache,
			new ApiErrorResponseWriter(new ApiErrorResponseFactory(Clock.fixed(NOW, ZoneOffset.UTC)), json));

	@ParameterizedTest
	@CsvSource({
			"1.9.0,1.8.99,426", "1.9.0,1.9.0,200", "1.9.0,1.9.1,200", "1.9.0,1.10.0,200",
			"1.9.0,1.11.0,200", "1.9.0,2.0.0,200", "1.10.0,1.9.0,426", "1.9.0,01.09.0,200"
	})
	@DisplayName("UNIT-001·006: 최신이 아닌 최소 버전과 숫자로 비교해 미만만 공통 426으로 거절한다")
	void enforcesNumericMinimumOnly(String minimum, String version, int status) throws Exception {
		when(cache.get(ANDROID)).thenReturn(snapshot(ANDROID, minimum));
		var request = validRequest("ANDROID", version);
		var response = perform(request);
		if (status == 426) {
			assertError(response, 426, "APP-APP-001", null);
			verifyNoInteractions(chain);
		} else {
			assertThat(response.getStatus()).isEqualTo(200);
			verify(chain).doFilter(request, response);
			verifyNoMoreInteractions(chain);
		}
		verify(cache).get(ANDROID);
	}

	@ParameterizedTest
	@MethodSource("invalidHeaders")
	@DisplayName("UNIT-002·006: 헤더 불량은 먼저 플랫폼부터 판단하고 캐시와 후속 체인을 건너뛴다")
	void rejectsInvalidHeaders(List<String> platforms, List<String> versions, String field, String code)
			throws Exception {
		var request = new MockHttpServletRequest("GET", PATH);
		platforms.forEach(value -> request.addHeader(PLATFORM, value));
		versions.forEach(value -> request.addHeader(VERSION, value));

		assertError(perform(request), 400, code, field);
		verifyNoInteractions(cache, chain);
	}

	static Stream<Arguments> invalidHeaders() {
		return Stream.concat(
				Stream.of(List.<String>of(), List.of(""), List.of(" "), List.of("WEB"), List.of("ios"),
						List.of("ANDROID", "ANDROID"), List.of("ANDROID", "IOS"), List.of("ANDROID,IOS"),
						List.of(INTERNAL))
						.map(values -> Arguments.of(values, List.of("1.9.0"), PLATFORM, "APP-VAL-004")),
				Stream.concat(
						Stream.of(List.<String>of(), List.of(""), List.of(" "), List.of("1.2"), List.of("-1.0.0"),
								List.of("1.9.0-alpha"), List.of("2147483648.0.0"), List.of("1.9.0", "1.9.0"),
								List.of("1.9.0", "2.0.0"), List.of("1.9.0,2.0.0"), List.of(INTERNAL))
								.map(values -> Arguments.of(List.of("ANDROID"), values, VERSION, "APP-VAL-001")),
						Stream.of(Arguments.of(List.of("WEB"), List.of("bad"), PLATFORM, "APP-VAL-004"))));
	}

	@ParameterizedTest
	@CsvSource({"0.0.0", "2147483647.0.0"})
	@DisplayName("UNIT-002: 0과 int 최댓값도 앱 버전 성분으로 유효하다")
	void acceptsVersionComponentBounds(String version) throws Exception {
		when(cache.get(ANDROID)).thenReturn(emptyPolicy());
		var request = validRequest("ANDROID", version);
		var response = perform(request);

		verify(chain).doFilter(request, response);
	}

	@Test
	@DisplayName("UNIT-003: iOS 무정책은 유효한 헤더만 통과하며 Android 정책을 공유하지 않는다")
	void separatesPlatformsAndStillValidatesMissingPolicy() throws Exception {
		when(cache.get(ANDROID)).thenReturn(snapshot(ANDROID, "1.9.0"));
		when(cache.get(IOS)).thenReturn(emptyPolicy());

		assertError(perform(validRequest("ANDROID", "1.8.0")), 426, "APP-APP-001", null);
		var ios = validRequest("IOS", "1.8.0");
		var response = perform(ios);
		assertThat(response.getStatus()).isEqualTo(200);
		assertError(perform(validRequest("IOS", "not-a-version")), 400, "APP-VAL-001", VERSION);
		verify(chain).doFilter(ios, response);
		verifyNoMoreInteractions(chain);
		verify(cache).get(ANDROID);
		verify(cache).get(IOS);
		verifyNoMoreInteractions(cache);
	}

	@ParameterizedTest
	@MethodSource("loadErrors")
	@DisplayName("UNIT-004·006: 조회 실패만 공통 503으로 바꾸고 다음 요청은 정상 처리한다")
	void returnsUnavailableOnlyForLookupErrors(RuntimeException exception) throws Exception {
		when(cache.get(ANDROID)).thenThrow(exception).thenReturn(emptyPolicy());

		assertError(perform(validRequest("ANDROID", "2.0.0")), 503, "APP-INFRA-001", null);
		verifyNoInteractions(chain);
		var recovered = validRequest("ANDROID", "2.0.0");
		var response = perform(recovered);
		verify(chain).doFilter(recovered, response);
	}

	static Stream<RuntimeException> loadErrors() {
		return Stream.of(new AppException(AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE, null, INTERNAL),
				new DataAccessResourceFailureException(INTERNAL), new CannotCreateTransactionException(INTERNAL));
	}

	@Test
	@DisplayName("UNIT-006: 조회 실패만 원래 예외를 APP_ERROR에 한 번 기록하고 헤더·토큰은 남기지 않는다")
	void logsOnlyLookupFailureAndKeepsRequestHeadersOut() throws Exception {
		var logger = (Logger) LoggerFactory.getLogger("APP_ERROR");
		var logs = new ListAppender<ILoggingEvent>() {
			@Override
			protected void append(ILoggingEvent event) {
				event.prepareForDeferredProcessing();
				super.append(event);
			}
		};
		var failure = new DataAccessResourceFailureException(INTERNAL);
		when(cache.get(ANDROID)).thenReturn(snapshot(ANDROID, "1.9.0")).thenThrow(failure);
		logs.start();
		logger.addAppender(logs);
		try (var context = MDC.putCloseable("requestId", "lookup-fixture")) {
			assertError(perform(validRequest("invalid-client-platform", "1.8.0")), 400, "APP-VAL-004", PLATFORM);
			assertError(perform(validRequest("ANDROID", "1.8.0")), 426, "APP-APP-001", null);
			assertThat(logs.list).isEmpty();

			var request = validRequest("ANDROID", "01.09.000");
			request.addHeader("Authorization", "Bearer test-only-sensitive-marker");
			assertError(perform(request), 503, "APP-INFRA-001", null);
			assertThat(logs.list).singleElement().satisfies(event -> {
				assertThat(event.getLevel()).isEqualTo(Level.ERROR);
				assertThat(event.getMDCPropertyMap()).containsEntry("errorCode", "APP-INFRA-001")
						.containsEntry("errorType", failure.getClass().getName())
						.containsEntry("requestId", "lookup-fixture");
				assertThat(((ThrowableProxy) event.getThrowableProxy()).getThrowable()).isSameAs(failure);
				assertThat(event.getFormattedMessage() + event.getMDCPropertyMap()
						+ event.getThrowableProxy().getMessage())
						.doesNotContain("ANDROID", "01.09.000", "test-only-sensitive-marker");
			});
			assertThat(MDC.get("errorCode")).isNull();
			assertThat(MDC.get("errorType")).isNull();
		} finally {
			logger.detachAppender(logs);
			logs.stop();
		}
	}

	@Test
	@DisplayName("UNIT-004: 후속 체인이 던진 예외는 정책 조회 실패로 처리하지 않는다")
	void leavesDownstreamExceptionAlone() throws Exception {
		when(cache.get(ANDROID)).thenReturn(emptyPolicy());
		var request = validRequest("ANDROID", "2.0.0");
		var response = new MockHttpServletResponse();
		var downstream = new ServletException(INTERNAL);
		doThrow(downstream).when(chain).doFilter(request, response);

		assertThatThrownBy(() -> filter.doFilter(request, response, chain)).isSameAs(downstream);
		assertThat(response.getStatus()).isEqualTo(200);
	}

	@ParameterizedTest
	@CsvSource({"GET,''", "GET,/prefix", "OPTIONS,''", "OPTIONS,/prefix"})
	@DisplayName("UNIT-005: 쿼리가 붙은 정확한 GET bootstrap과 OPTIONS는 헤더 검사 없이 통과한다")
	void bypassesOnlyTheUnconditionalRequests(String method, String context) throws Exception {
		String path = method.equals("GET") ? BOOTSTRAP : PATH;
		var request = new MockHttpServletRequest(method, context + path);
		request.setContextPath(context);
		request.setQueryString("platform=IOS");

		var response = perform(request);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(cache);
	}

	@ParameterizedTest
	@CsvSource({
			"HEAD,/api/v1/app/bootstrap", "POST,/api/v1/app/bootstrap", "GET,/api/v1/app/bootstrap/",
			"GET,/api/v1/app/bootstrap/sub", "GET,/api/v1/app/bootstrap-alike", "GET,/api/v1/app/%62ootstrap"
	})
	@DisplayName("UNIT-005: 메서드·슬래시·인코딩·하위 경로 변형은 버전 검사 대상이다")
	void doesNotWidenBootstrapExemption(String method, String path) throws Exception {
		var request = new MockHttpServletRequest(method, "/prefix" + path);
		request.setContextPath("/prefix");

		assertError(perform(request), 400, "APP-VAL-004", PLATFORM);
		verifyNoInteractions(cache, chain);
	}

	private MockHttpServletResponse perform(MockHttpServletRequest request) throws Exception {
		var response = new MockHttpServletResponse();
		filter.doFilter(request, response, chain);
		return response;
	}

	private void assertError(MockHttpServletResponse response, int status, String code, String field) throws Exception {
		assertThat(response.getStatus()).isEqualTo(status);
		assertThat(response.getContentType()).startsWith("application/json");
		assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
		String content = response.getContentAsString();
		assertThat(content).doesNotContain(INTERNAL);
		var body = json.readTree(content);
		assertThat(body.path("status").asText()).isEqualTo("error");
		assertThat(body.path("timestamp").asText()).isEqualTo(NOW.toString());
		assertThat(body.path("message").asText()).isNotBlank();
		assertThat(body.at("/errorDetail/code").asText()).isEqualTo(code);
		assertThat(body.at("/errorDetail/field").textValue()).isEqualTo(field);
		assertThat(body.at("/errorDetail/reason").asText()).isNotBlank();
	}

	private static MockHttpServletRequest validRequest(String platform, String version) {
		var request = new MockHttpServletRequest("GET", PATH);
		request.addHeader(PLATFORM, platform);
		request.addHeader(VERSION, version);
		return request;
	}

	private static BootstrapSnapshot snapshot(DevicePlatform platform, String minimum) {
		var policy = new VersionPolicy(platform, AppVersion.parse(minimum, "minimum"), new AppVersion(1, 11, 0),
				"store-fixture", NOW);
		return new BootstrapSnapshot(policy, List.of(), null, Optional.empty());
	}

	private static BootstrapSnapshot emptyPolicy() {
		return new BootstrapSnapshot(null, List.of(), null, Optional.empty());
	}
}
