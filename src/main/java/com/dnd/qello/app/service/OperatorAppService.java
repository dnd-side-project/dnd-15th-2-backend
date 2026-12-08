package com.dnd.qello.app.service;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.domain.Notice;
import com.dnd.qello.app.domain.Notice.Publication;
import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.app.repository.NoticeRepository;
import com.dnd.qello.app.repository.VersionPolicyRepository;
import com.dnd.qello.auth.domain.DevicePlatform;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorAppService {

	private final VersionPolicyRepository versionPolicies;
	private final NoticeRepository notices;
	private final BootstrapCache cache;
	private final Clock clock;

	public List<VersionPolicy> versionPolicies() {
		return versionPolicies.findAll();
	}

	public List<Notice> notices() {
		return notices.findAll();
	}

	@Transactional
	public VersionPolicy updatePolicy(DevicePlatform platform, AppVersion minimum, AppVersion latest, String storeUrl) {
		VersionPolicy updated = versionPolicies
				.upsert(new VersionPolicy(platform, minimum, latest, storeUrl, clock.instant()));
		invalidateAfterCommit();
		return updated;
	}

	@Transactional
	public Notice createNotice(Publication publication) {
		Notice created = notices.insert(publication, clock.instant());
		invalidateAfterCommit();
		return created;
	}

	@Transactional
	public Notice updateNotice(long id, Publication publication) {
		Notice updated = notices.update(id, publication, clock.instant())
				.orElseThrow(OperatorAppService::noticeNotFound);
		invalidateAfterCommit();
		return updated;
	}

	@Transactional
	public Notice deactivateNotice(long id) {
		Notice deactivated = notices.deactivate(id, clock.instant()).orElseThrow(OperatorAppService::noticeNotFound);
		invalidateAfterCommit();
		return deactivated;
	}

	private void invalidateAfterCommit() {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				cache.invalidate();
			}
		});
	}

	private static AppException noticeNotFound() {
		return new AppException(AppErrorCode.NOTICE_NOT_FOUND, "noticeId", null);
	}
}
