/**
 * Created at: 2026-08-19T15:29:03+09:00
 * Source scenario: TEST-PLAN-GH-170-FEED-READ-INTERACTION-API-UNIT-013,
 * UNIT-014, TEST-PLAN-GH-300-FEED-MEDIA-VIEW-URL-UNIT-005 (added 2026-10-02T17:02:54+09:00),
 * TEST-PLAN-GH-300-FEED-MEDIA-VIEW-URL-UNIT-009 (added 2026-10-02T17:33:30+09:00),
 * TEST-PLAN-GH-481-SENT-POST-DIRECTION-UNIT-001, UNIT-002 (added 2026-12-31T17:20:12+09:00)
 */
package com.dnd.qello.feed.web;

import java.net.MalformedURLException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;

import com.dnd.qello.common.web.MockMvcTestSupport;
import com.dnd.qello.common.web.response.ApiResponseFactory;
import com.dnd.qello.feed.error.FeedErrorCode;
import com.dnd.qello.feed.error.FeedException;
import com.dnd.qello.feed.service.FeedInteractionApplicationService;
import com.dnd.qello.feed.view.MediaView;
import com.dnd.qello.feed.view.SentPostCard;
import com.dnd.qello.feed.view.SentPostDetail;
import com.dnd.qello.feed.view.SentPostFilter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SentPostApiMockMvcTest {

	private static final Instant NOW = Instant.parse("2026-08-19T06:00:00Z");
	private static final long SENDER_ID = 11L;
	private static final long POST_ID = 41L;

	@Mock
	private FeedInteractionApplicationService applicationService;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = buildMockMvc(true);
	}

	@Test
	@DisplayName("목록은 기본 필터·limit을 인증 subject로 위임하고 privacy-safe ApiResponse를 반환한다")
	void listDelegatesDefaultsAndReturnsPrivacySafeApiResponse() throws Exception {
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20))
			.thenReturn(List.of(sentPostCard()));

		mockMvc.perform(get("/api/v1/direction/posts"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.cards[0].postId").value(POST_ID))
			.andExpect(jsonPath("$.data.cards[0].senderId").doesNotExist())
			.andExpect(jsonPath("$.data.cards[0].latitude").doesNotExist());

		verify(applicationService).listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20);
	}

	@Test
	@DisplayName("목록 카드의 첨부 이미지는 media의 mediaId·url·expiresAt으로 나가고 mediaIds와 storage key는 나가지 않는다")
	void listExposesMediaViewUrlsWithoutStorageKey() throws Exception {
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20))
			.thenReturn(List.of(sentPostCard()));

		mockMvc.perform(get("/api/v1/direction/posts"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.cards[0].media[0].mediaId").value(3))
			.andExpect(jsonPath("$.data.cards[0].media[0].url").value("https://media.example.test/view/3?signature=test"))
			.andExpect(jsonPath("$.data.cards[0].media[0].expiresAt").value("2026-08-19T06:05:00Z"))
			.andExpect(jsonPath("$.data.cards[0].media[0].storageKey").doesNotExist())
			.andExpect(jsonPath("$.data.cards[0].mediaIds").doesNotExist());
	}

	@Test
	@DisplayName("상세 카드의 첨부 이미지도 media의 mediaId·url·expiresAt으로 나가고 mediaIds와 storage key는 나가지 않는다")
	void detailExposesMediaViewUrlsWithoutStorageKey() throws Exception {
		when(applicationService.sentPostDetail(SENDER_ID, POST_ID)).thenReturn(new SentPostDetail(sentPostCard(), NOW));

		mockMvc.perform(get("/api/v1/direction/posts/{postId}", POST_ID))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.card.media[0].mediaId").value(3))
			.andExpect(jsonPath("$.data.card.media[0].url").value("https://media.example.test/view/3?signature=test"))
			.andExpect(jsonPath("$.data.card.media[0].expiresAt").value("2026-08-19T06:05:00Z"))
			.andExpect(jsonPath("$.data.card.media[0].storageKey").doesNotExist())
			.andExpect(jsonPath("$.data.card.mediaIds").doesNotExist());
	}

	@Test
	@DisplayName("목록과 상세 카드는 발송 당시 선택한 방향을 segmentKey로 내려주고 발송 원점은 내려주지 않는다")
	void exposesSelectedSegmentKeyWithoutOrigin() throws Exception {
		SentPostCard card = sentPostCard("NW");
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20)).thenReturn(List.of(card));
		when(applicationService.sentPostDetail(SENDER_ID, POST_ID)).thenReturn(new SentPostDetail(card, NOW));

		mockMvc.perform(get("/api/v1/direction/posts"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cards[0].segmentKey").value("NW"))
				.andExpect(jsonPath("$.data.cards[0].originPosition").doesNotExist())
				.andExpect(jsonPath("$.data.cards[0].originCellId").doesNotExist());
		mockMvc.perform(get("/api/v1/direction/posts/{postId}", POST_ID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.card.segmentKey").value("NW"))
				.andExpect(jsonPath("$.data.card.originPosition").doesNotExist())
				.andExpect(jsonPath("$.data.card.originCellId").doesNotExist());
	}

	@Test
	@DisplayName("선택한 방향이 없는 질문글도 방향 값 없이 나머지 카드 값을 그대로 내려준다")
	void keepsCardWhenSegmentKeyIsMissing() throws Exception {
		SentPostCard card = sentPostCard(null);
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20)).thenReturn(List.of(card));
		when(applicationService.sentPostDetail(SENDER_ID, POST_ID)).thenReturn(new SentPostDetail(card, NOW));

		mockMvc.perform(get("/api/v1/direction/posts"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cards[0].postId").value(POST_ID))
				.andExpect(jsonPath("$.data.cards[0].answerCount").value(2))
				.andExpect(jsonPath("$.data.cards[0].segmentKey").doesNotExist());
		mockMvc.perform(get("/api/v1/direction/posts/{postId}", POST_ID))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.card.postId").value(POST_ID))
				.andExpect(jsonPath("$.data.card.answerCount").value(2))
				.andExpect(jsonPath("$.data.card.segmentKey").doesNotExist());
	}

	@Test
	@DisplayName("반환 건수가 limit과 같으면 nextCursor를 채우고 적으면 null이다")
	void fillsNextCursorOnlyWhenPageIsFull() throws Exception {
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 1))
			.thenReturn(List.of(sentPostCard()));

		mockMvc.perform(get("/api/v1/direction/posts").param("limit", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.nextCursor.postId").value(POST_ID));

		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 20))
			.thenReturn(List.of(sentPostCard()));

		mockMvc.perform(get("/api/v1/direction/posts"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.nextCursor").doesNotExist());
	}

	@Test
	@DisplayName("상세는 인증 subject로 위임하고 남의 질문글이면 SENT_POST_NOT_FOUND 404를 반환한다")
	void detailDelegatesAndMapsMissingPostTo404() throws Exception {
		when(applicationService.sentPostDetail(SENDER_ID, POST_ID))
			.thenReturn(new SentPostDetail(sentPostCard(), NOW));

		mockMvc.perform(get("/api/v1/direction/posts/{postId}", POST_ID))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.card.postId").value(POST_ID))
			.andExpect(jsonPath("$.data.answersReadAt").isString());

		when(applicationService.sentPostDetail(SENDER_ID, 999L))
			.thenThrow(new FeedException(FeedErrorCode.SENT_POST_NOT_FOUND));

		mockMvc.perform(get("/api/v1/direction/posts/{postId}", 999L))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.errorDetail.code").value(FeedErrorCode.SENT_POST_NOT_FOUND.code()));
	}

	@Test
	@DisplayName("limit·cursor 검증 실패는 애플리케이션 계층 오류 코드로 400을 반환한다")
	void mapsValidationFailuresTo400() throws Exception {
		when(applicationService.listSentPosts(SENDER_ID, SentPostFilter.ALL, null, null, 51))
			.thenThrow(new FeedException(FeedErrorCode.LIMIT_OUT_OF_RANGE));

		mockMvc.perform(get("/api/v1/direction/posts").param("limit", "51"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errorDetail.code").value(FeedErrorCode.LIMIT_OUT_OF_RANGE.code()));

		when(applicationService.listSentPosts(eq(SENDER_ID), eq(SentPostFilter.ALL), any(Instant.class), isNull(), anyInt()))
			.thenThrow(new FeedException(FeedErrorCode.CURSOR_INCOMPLETE));

		mockMvc.perform(get("/api/v1/direction/posts").param("cursorSubmittedAt", NOW.toString()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errorDetail.code").value(FeedErrorCode.CURSOR_INCOMPLETE.code()));
	}

	@Test
	@DisplayName("인증 정보가 없으면 두 GET 경로 모두 401이고 application service를 호출하지 않는다")
	void allEndpointsRequireAuthentication() throws Exception {
		MockMvc unauthenticatedMockMvc = buildMockMvc(false);

		unauthenticatedMockMvc.perform(get("/api/v1/direction/posts")).andExpect(status().isUnauthorized());
		unauthenticatedMockMvc.perform(get("/api/v1/direction/posts/{postId}", POST_ID))
				.andExpect(status().isUnauthorized());

		verify(applicationService, never()).listSentPosts(anyLong(), any(), any(), any(), anyInt());
		verify(applicationService, never()).sentPostDetail(anyLong(), anyLong());
	}

	private MockMvc buildMockMvc(boolean authenticated) {
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		return MockMvcTestSupport.standalone(
				new SentPostController(applicationService, new ApiResponseFactory(clock)), authenticated, SENDER_ID,
				clock);
	}

	private static SentPostCard sentPostCard() {
		return sentPostCard("N");
	}

	private static SentPostCard sentPostCard(String segmentKey) {
		return new SentPostCard(POST_ID, "질문", "본문", List.of(mediaView()), "KR-11", segmentKey, NOW.minusSeconds(60),
				NOW.plusSeconds(3600), 2, 1, 0);
	}

	private static MediaView mediaView() {
		try {
			return new MediaView(3L, URI.create("https://media.example.test/view/3?signature=test").toURL(),
					NOW.plusSeconds(300));
		} catch (MalformedURLException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
