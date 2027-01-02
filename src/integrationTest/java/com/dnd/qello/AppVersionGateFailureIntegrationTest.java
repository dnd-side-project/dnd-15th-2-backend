/**
 * Created at: 2027-01-02T14:55:09+09:00
 * Source scenario: TEST-PLAN-GH-479-APP-VERSION-GATE-INT-010
 */
package com.dnd.qello;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.BootstrapSnapshotLoader;
import com.dnd.qello.app.service.OperatorAppService;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.filtering.service.FilterReleaseRegistryService;

import static com.dnd.qello.AppVersionGateIntegrationTest.SUPPORTED;
import static com.dnd.qello.AppVersionGateIntegrationTest.cleanUpQuestions;
import static com.dnd.qello.AppVersionGateIntegrationTest.createUser;
import static com.dnd.qello.AppVersionGateIntegrationTest.prepareQuestion;
import static com.dnd.qello.AppVersionGateIntegrationTest.submission;
import static com.dnd.qello.auth.domain.DevicePlatform.ANDROID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class AppVersionGateFailureIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String INTERNAL = "internal-loader-failure";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private Clock clock;
	@Autowired
	private BootstrapCache cache;
	@Autowired
	private AccessTokenIssuer tokens;
	@Autowired
	private OperatorAppService policies;
	@Autowired
	private FilterReleaseRegistryService releases;
	@MockitoSpyBean
	private BootstrapSnapshotLoader loader;

	private long user;

	@AfterEach
	void cleanUp() {
		cleanUpQuestions(jdbc, user);
		jdbc.update("DELETE FROM app_version_policy WHERE platform = 'ANDROID'");
		cache.invalidate();
	}

	@ParameterizedTest
	@EnumSource(LoadFailure.class)
	@DisplayName("INT-010: 정책 조회 장애는 저장 없이 503이고 복구 후 같은 키로 등록된다")
	void rejectsWritesWhilePolicyIsUnavailable(LoadFailure failure) throws Exception {
		user = createUser(jdbc);
		String bearer = "Bearer " + tokens.issue(user, AccountRole.USER, 1L).value();
		String key = UUID.randomUUID().toString();
		var question = prepareQuestion(jdbc, mvc, releases, user, clock.instant(), bearer);
		policies.updatePolicy(ANDROID, new AppVersion(1, 0, 1), new AppVersion(2, 0, 0), "store-fixture");
		doThrow(failure.exception()).doCallRealMethod().when(loader).load(eq(ANDROID), any());
		var before = writeCounts();

		mvc.perform(submission(question, SUPPORTED, bearer, key)).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.status").value("error"))
				.andExpect(jsonPath("$.errorDetail.code").value("APP-INFRA-001"))
				.andExpect(jsonPath("$.data").doesNotExist())
				.andExpect(content().string(not(containsString(INTERNAL))));
		assertThat(writeCounts()).isEqualTo(before);

		mvc.perform(submission(question, SUPPORTED, bearer, key)).andExpect(status().isAccepted());
		assertThat(writeCounts().getFirst()).isEqualTo(before.getFirst() + 1);
	}

	private List<Integer> writeCounts() {
		return List.of("direction_post", "post_audience", "post_recipient", "outbox_event", "filter_job").stream()
				.map(table -> jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class)).toList();
	}

	private enum LoadFailure {
		RETRY_LIMIT, DATABASE, TRANSACTION;

		RuntimeException exception() {
			return switch (this) {
				case RETRY_LIMIT -> new AppException(AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE, null, INTERNAL);
				case DATABASE -> new DataAccessResourceFailureException(INTERNAL);
				case TRANSACTION -> new CannotCreateTransactionException(INTERNAL);
			};
		}
	}
}
