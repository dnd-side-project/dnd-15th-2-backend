package com.dnd.qello.auth.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.RawPassword;
import com.dnd.qello.auth.security.otp.TotpSecret;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;

import lombok.RequiredArgsConstructor;

// 설정이 켜져 있을 때만 초기 운영자를 만들고 TOTP secret을 등록한다.
//
// Flyway 시드 migration을 쓰지 않는 이유는 비밀번호 해시가 저장소에 남기 때문이다.
// 모든 환경이 같은 비밀번호를 갖게 되고, 바꾸려면 적용된 migration을 고쳐야 한다.
//
// TOTP secret은 운영자를 만들기 전에 형식을 검사한다(#377). 형식이 틀린 secret으로 운영자만 만들어지면 그 운영자는
// OTP 없이 남아 로그인할 수 없다. 이미 있는 운영자도 secret이 비어 있으면 여기서 등록한다.
@Component
@ConditionalOnProperty(prefix = "qello.auth.operator-seed", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class OperatorSeedRunner implements ApplicationRunner {

	private static final Logger LOG = LoggerFactory.getLogger(OperatorSeedRunner.class);

	private final OperatorSeedService operatorSeedService;
	private final OperatorOtpEnrollmentService otpEnrollmentService;
	private final OperatorSeedProperties properties;

	@Override
	public void run(ApplicationArguments args) {
		LoginId loginId = LoginId.of(properties.loginId());
		TotpSecret totpSecret = TotpSecret.fromBase32(properties.totpSecret());
		boolean created = operatorSeedService.seedIfAbsent(
				loginId,
				new RawPassword(properties.password()),
				properties.nickname(),
				properties.coarseRegionCode(),
				properties.locale(),
				properties.timezone());
		boolean enrolled = otpEnrollmentService.enrollIfAbsent(loginId, totpSecret);

		// loginId와 결과까지만 남긴다. 비밀번호와 TOTP secret은 어떤 형태로도 로그에 넣지 않는다.
		LOG.info("operator seed finished for loginId={} created={} otpEnrolled={}",
				loginId.value(), created, enrolled);
	}

}
