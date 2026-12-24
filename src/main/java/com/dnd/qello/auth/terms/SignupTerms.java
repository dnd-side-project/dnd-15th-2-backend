package com.dnd.qello.auth.terms;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.terms.TermsAgreement.Type;
import com.dnd.qello.terms.TermsProperties;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SignupTerms {

	private final TermsProperties properties;

	public CurrentVersions validate(List<TermsAgreement> agreements, Instant now) {
		CurrentVersions versions = currentVersions(now);
		if (agreements == null || agreements.size() != Type.values().length) {
			throw invalidAgreements();
		}
		Map<Type, String> submitted = new EnumMap<>(Type.class);
		for (TermsAgreement agreement : agreements) {
			if (agreement == null || agreement.termsType() == null || submitted.containsKey(agreement.termsType())) {
				throw invalidAgreements();
			}
			if (!validVersion(agreement.termsVersion())) {
				throw new AuthException(AuthErrorCode.INVALID_TERMS_VERSION, "agreements", "약관 버전 형식이 올바르지 않습니다");
			}
			submitted.put(agreement.termsType(), agreement.termsVersion());
		}
		if (!versions.service().equals(submitted.get(Type.SERVICE))
				|| !versions.privacy().equals(submitted.get(Type.PRIVACY))
				|| !versions.location().equals(submitted.get(Type.LOCATION))) {
			throw new AuthException(AuthErrorCode.SIGNUP_TERMS_VERSION_MISMATCH, "agreements", "현재 약관 버전으로 동의해야 합니다");
		}
		return versions;
	}

	private CurrentVersions currentVersions(Instant now) {
		var service = properties.serviceSchedule().currentAt(now);
		var privacy = properties.privacySchedule().currentAt(now);
		var location = properties.locationSchedule().currentAt(now);
		if (service.isEmpty() || privacy.isEmpty() || location.isEmpty()) {
			throw new AuthException(AuthErrorCode.SIGNUP_TERMS_UNAVAILABLE, null, "현재 가입 약관을 사용할 수 없습니다");
		}
		return new CurrentVersions(service.get().version(), privacy.get().version(), location.get().version());
	}

	private boolean validVersion(String version) {
		return version != null && !version.isEmpty() && version.length() <= 100
				&& !whitespace(version.codePointAt(0)) && !whitespace(version.codePointBefore(version.length()));
	}

	private boolean whitespace(int codePoint) {
		return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0x85;
	}

	private AuthException invalidAgreements() {
		return new AuthException(AuthErrorCode.INVALID_SIGNUP_AGREEMENTS, "agreements", "필수 약관에 각각 한 번 동의해야 합니다");
	}

	public record CurrentVersions(String service, String privacy, String location) {
	}
}
