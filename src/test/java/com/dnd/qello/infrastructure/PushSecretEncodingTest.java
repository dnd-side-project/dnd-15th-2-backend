package com.dnd.qello.infrastructure;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * <pre>
 * Created at: 2026-11-20T11:03:20Z
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-UNIT-001
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-UNIT-002
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-UNIT-003
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-UNIT-004
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-UNIT-001
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-UNIT-002
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-UNIT-003
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-UNIT-004
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-UNIT-005
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-001
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-002
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-003
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-004
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-005
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-006
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-007
 * D-9 scenarios added at: 2026-12-04T15:07:53+09:00
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-001 (added 2026-12-04T03:59:02+09:00)
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-002 (added 2026-12-04T03:59:02+09:00)
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-003 (added 2026-12-04T03:59:02+09:00)
 * Source scenario: TEST-PLAN-GH-424-CLOSE-PLAINTEXT-8080-UNIT-002 (added 2026-12-23T01:04:31+09:00)
 * Source scenario: TEST-PLAN-GH-428-OPERATOR-SEED-ACTIVATION-UNIT-001 through UNIT-002
 * D-12 A scenarios added at: 2026-12-23T13:01:42Z
 * Source scenario: TEST-PLAN-GH-429-AUTH-FCM-ROTATION-UNIT-001
 * Source scenario: TEST-PLAN-GH-429-AUTH-FCM-ROTATION-UNIT-002
 * Source scenario: TEST-PLAN-GH-436-SEED-OFF-UNIT-001 (added 2026-12-24T01:52:45+09:00)
 * </pre>
 */
class PushSecretEncodingTest {

	@TempDir
	Path temporary;

	private static final String RUNTIME = """
			import ast, base64, io, json
			from contextlib import redirect_stdout, redirect_stderr
			from pathlib import Path

			template = Path("infra/modules/app-server/user_data.sh.tftpl").read_text()
			source = template.split("# BEGIN QELLO RUNTIME\\n", 1)[1].split("# END QELLO RUNTIME\\n", 1)[0]
			runtime = {}
			exec(compile(ast.parse(source), "<actual-qello-runtime>", "exec"), runtime)
			keys = runtime["PUSH_KEYS"]
			credential = {
			    "type": "service_account", "project_id": "fixture-project",
			    "private_key_id": "fixture-key", "private_key": "FAKE PEM\\nline$\\\\'\\\"\\nEND\\n",
			    "client_email": "fixture@example.invalid", "token_uri": "https://example.invalid/token",
			}
			values = {
			    "QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_KEY_ID": "fixture-key",
			    "QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_ENCRYPTION_KEY_BASE64":
			        base64.b64encode(bytes(range(32))).decode(),
			    "QELLO_NOTIFICATION_PUSH_TOKEN_FINGERPRINT_KEY_BASE64":
			        base64.b64encode(bytes(range(32, 64))).decode(),
			    "QELLO_NOTIFICATION_PUSH_FCM_PROJECT_ID": "fixture-project",
			    "QELLO_NOTIFICATION_PUSH_FCM_CREDENTIAL_JSON": json.dumps(credential, indent=2),
			}
			coordinate = {
			    "QELLO_COORDINATE_CURRENT_KEY_ID": "fixture-coordinate",
			    "QELLO_COORDINATE_CURRENT_KEY_BASE64": base64.b64encode(bytes(range(64, 96))).decode(),
			}
			coordinate_id = "QELLO_COORDINATE_CURRENT_KEY_ID"
			coordinate_key = "QELLO_COORDINATE_CURRENT_KEY_BASE64"

			def rejects_coordinate(candidate):
			    output = io.StringIO()
			    with redirect_stdout(output), redirect_stderr(output):
			        try:
			            runtime["validate_coordinate"](candidate)
			        except (ValueError, KeyError) as error:
			            assert all(value not in str(error) for value in candidate.values()
			                       if isinstance(value, str) and value.strip())
			        else:
			            raise AssertionError("invalid coordinate input accepted")
			    assert output.getvalue() == "", "coordinate validation exposed output"
			base_env = ("APP_IMAGE='fixture.invalid/app:old'\\nSPRING_PROFILES_ACTIVE=test\\n"
			            "QELLO_DB_NAME=qello\\nQELLO_DB_USERNAME=fixture\\n"
			            "QELLO_DB_PASSWORD=fixture-db\\nQELLO_MEDIA_BUCKET=fixture-bucket\\n"
			            "QELLO_AUTH_ACCESS_TOKEN_SECRET=fixture-auth\\n")
			""";

	// 운영자 환경변수 이름과 시드 비활성 상수는 앱 계약(D-9, D-13)에서 독립적으로 정한 기대값이다.
	// runtime 목록을 기대값으로 쓰면 목록에서 하나가 빠져도 테스트가 통과하므로 여기서 다시 적는다.
	private static final String OPERATOR = """
			otp_id = "QELLO_OPERATOR_OTP_CURRENT_KEY_ID"
			otp_key = "QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64"
			constants = {"QELLO_AUTH_OPERATOR_SEED_ENABLED": "false"}
			otp = {otp_id: "fixture-operator-otp",
			       otp_key: base64.b64encode(bytes(range(128, 160))).decode()}
			keys_in_use = {**values, **coordinate}
			LF, CRLF, TAB = chr(10), chr(13) + chr(10), chr(9)
			HANGUL, EMOJI = chr(0xAC00), chr(0x1F600)

			def check(function, candidate, label, accepted):
			    output = io.StringIO()
			    with redirect_stdout(output), redirect_stderr(output):
			        try:
			            runtime[function](candidate)
			        except (ValueError, KeyError) as error:
			            assert not accepted, function + " rejected valid case " + label
			            assert all(value not in str(error) for value in candidate.values()
			                       if isinstance(value, str) and value.strip()), function + " exposed " + label
			        else:
			            assert accepted, function + " accepted invalid case " + label
			    assert output.getvalue() == "", function + " printed output for " + label

			def check_otp(field, cases, accepted):
			    for label, value in cases:
			        check("validate_operator_otp", {**keys_in_use, **otp, field: value}, label, accepted)
			""";

	@Test
	@DisplayName("UNIT001: credential JSON을 필드 손상 없이 물리 한 줄로 정규화한다")
	void credentialRoundTrip() throws Exception {
		run("""
				runtime["validate_push"](values)
				assert json.loads(values[keys[4]]) == credential
				assert "\\n" not in values[keys[4]]
				assignments = runtime["update_env"](base_env, values).splitlines()
				assert len([line for line in assignments if line.startswith(keys[4] + "=")]) == 1
				assert len(assignments) == len(base_env.splitlines()) + 5
				""");
	}

	@Test
	@DisplayName("GH429-UNIT001: 서명 키는 UTF-8 32바이트 이상을 원형 보존하고 누락·빈 값은 노출 없이 거부한다")
	void signingKeyUtf8Boundary() throws Exception {
		run(OPERATOR + """
				key = "QELLO_AUTH_ACCESS_TOKEN_SECRET"
				prefix = "FIXTURE-AUTH$'" + HANGUL
				for size in (31, 32, 33):
				    original = prefix + "a" * (size - len(prefix.encode("utf-8")) - 1) + " "
				    assert len(original.encode("utf-8")) == size
				    candidate = {key: original}
				    check("validate_auth", candidate, str(size), size >= 32)
				    assert candidate[key] == original, "validation changed signing input"
				for candidate in ({}, {key: ""}, {key: " " * 32}, {key: "a" * 32 + chr(0)}):
				    check("validate_auth", candidate, "unusable signing key", False)
				""");
	}

	@Test
	@DisplayName("GH429-UNIT002: FCM JSON round-trip과 등록 전 4 KiB 승인 경계는 서로 독립이다")
	void credentialRoundTripAndRegistrationBoundary() throws Exception {
		run(OPERATOR + """
				field = keys[4]
				special = {**credential, "private_key": "FIXTURE_FCM_429_" + HANGUL + credential["private_key"]}
				compact_input = json.dumps(special, ensure_ascii=False)
				for size, approved in ((4096, True), (4097, False)):
				    raw = compact_input + " " * (size - len(compact_input.encode("utf-8")))
				    candidate = {**values, field: raw}
				    check("validate_push", candidate, str(size), True)
				    assert json.loads(candidate[field]) == special, "credential fields changed"
				    assert "\\n" not in candidate[field] and len(candidate[field].encode("utf-8")) < 4096
				    assert len(raw.encode("utf-8")) == size
				    assert (len(raw.encode("utf-8")) <= 4096) == approved, "wrong registration boundary"
				for raw in (compact_input[:-1], json.dumps({**special, "project_id": "different"})):
				    check("validate_push", {**values, field: raw}, "invalid credential", False)
				""");
	}

	@Test
	@DisplayName("UNIT002: 일반 dotenv 값의 dollar와 따옴표를 literal로 인코딩한다")
	void literalDotenvEncoding() throws Exception {
		run("""
				assert runtime["dotenv"]("") == "''"
				assert runtime["dotenv"]("${UNSET} $$") == "'${UNSET} $$'"
				assert runtime["dotenv"]("a'b") == "'a\\\\'b'"
				""");
	}

	@Test
	@DisplayName("UNIT003: 닫는 따옴표 앞 backslash가 있는 값을 JSON escape로 보존한다")
	void escapedDotenvEncoding() throws Exception {
		run("""
				for value in ("tail" + chr(92), "a" + chr(92) + "'$"):
				    encoded = runtime["dotenv"](value)
				    assert encoded.startswith('"') and encoded.endswith('"')
				    assert json.loads(encoded.replace("$$", "$")) == value
				""");
	}

	@Test
	@DisplayName("UNIT004: CRLF와 무관한 여러 줄 설정을 보존하고 중복 할당을 멱등 갱신한다")
	void multilinePreservation() throws Exception {
		run("""
				runtime["validate_push"](values)
				unrelated = ("# fixture\\r\\nOTHER='first\\r\\n" + keys[0] +
				             "=inside-unrelated\\r\\nlast'\\r\\n")
				original = unrelated + keys[0] + "=obsolete\\r\\nexport " + keys[0] + "='duplicate'\\r\\n"
				updated = runtime["update_env"](original, values)
				assert updated.startswith(unrelated)
				assert "obsolete" not in updated and "duplicate" not in updated
				assert updated.count(keys[0] + "=") == 2
				assert runtime["update_env"](updated, values) == updated
				unrelated += ("OTHER_COORDINATE='first\\r\\n" + coordinate_id +
				              "=inside-coordinate\\r\\nlast'\\r\\n")
				original = unrelated + runtime["update_env"](base_env, values).replace("\\n", "\\r\\n")
				for key in coordinate:
				    original += key + "=obsolete\\r\\nexport " + key + "='duplicate'\\r\\n"
				replacement = {
				    coordinate_id: "fixture-coordinate-next$'id",
				    coordinate_key: base64.b64encode(bytes(range(96, 128))).decode(),
				}
				runtime["validate_coordinate"]({**values, **replacement})
				updated = runtime["update_env"](original, replacement)
				preserved = unrelated + runtime["update_env"](base_env, values).replace("\\n", "\\r\\n")
				assert updated == preserved + "".join(
				    key + "=" + runtime["dotenv"](value) + "\\n" for key, value in replacement.items())
				assert "obsolete" not in updated and "duplicate" not in updated
				assert updated.count(coordinate_id + "=") == 2
				assert updated.count(coordinate_key + "=") == 1
				assert runtime["update_env"](updated, replacement) == updated
				""");
	}

	@Test
	@DisplayName("D6 UNIT001: 좌표 key ID를 문자 수가 아닌 UTF-8 255-byte 경계로 검증한다")
	void coordinateIdUtf8Boundary() throws Exception {
		run("""
				for identifier in ("a", "a" * 255, "가" * 85, "가" * 84 + "abc"):
				    candidate = {**values, **coordinate, coordinate_id: identifier}
				    runtime["validate_coordinate"](candidate)
				    assert candidate[coordinate_id] == identifier
				    assert candidate[coordinate_key] == coordinate[coordinate_key]
				for identifier in ("a" * 256, "가" * 85 + "a", "가" * 86):
				    rejects_coordinate({**values, **coordinate, coordinate_id: identifier})
				""");
	}

	@Test
	@DisplayName("D6 UNIT002: 좌표 key는 canonical Base64 32 bytes만 허용하고 오류 원문을 노출하지 않는다")
	void coordinateCanonicalBase64() throws Exception {
		run("""
				runtime["validate_coordinate"]({**values, **coordinate})
				canonical = coordinate[coordinate_key]
				alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
				noncanonical = canonical[:-2] + alphabet[alphabet.index(canonical[-2]) + 1] + "="
				invalid = [base64.b64encode(bytes(range(size))).decode() for size in (0, 16, 31, 33, 64)]
				invalid += [
				    "!" + canonical[1:], canonical[:-1], canonical + "=", canonical[:-2] + "==",
				    canonical[:8] + "=" + canonical[9:], noncanonical,
				    " " + canonical, canonical + " ", canonical[:8] + " " + canonical[8:],
				    canonical + "\\n", canonical[:8] + "\\r\\n" + canonical[8:],
				    base64.urlsafe_b64encode(bytes([255]) * 32).decode(),
				]
				for encoded in invalid:
				    rejects_coordinate({**values, **coordinate, coordinate_key: encoded})
				""");
	}

	@Test
	@DisplayName("D6 UNIT003: 좌표 key와 push AES 및 fingerprint key의 목적별 분리를 검증한다")
	void coordinateKeySeparation() throws Exception {
		run("""
				runtime["validate_push"](values)
				runtime["validate_coordinate"]({**values, **coordinate})
				for push_key in (
				    "QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_ENCRYPTION_KEY_BASE64",
				    "QELLO_NOTIFICATION_PUSH_TOKEN_FINGERPRINT_KEY_BASE64",
				):
				    rejects_coordinate({**values, **coordinate, coordinate_key: values[push_key]})
				""");
	}

	@Test
	@DisplayName("D6 UNIT004: 두 좌표 필드의 누락·빈 값·공백·NUL·비문자열을 각각 거부한다")
	void coordinateRequiredFields() throws Exception {
		run("""
				runtime["validate_coordinate"]({**values, **coordinate})
				for key in (coordinate_id, coordinate_key):
				    candidate = {**values, **coordinate}
				    del candidate[key]
				    rejects_coordinate(candidate)
				    for invalid in ("", " \\t\\r\\n", chr(0), coordinate[key] + chr(0),
				                    None, 7, False, [], {}):
				        rejects_coordinate({**values, **coordinate, key: invalid})
				""");
	}

	@Test
	@DisplayName("D9 UNIT001: 운영자 OTP key ID를 문자 수가 아닌 UTF-8 255-byte 경계와 필수 값 규칙으로 검증한다")
	void operatorOtpIdUtf8Boundary() throws Exception {
		run(OPERATOR + """
				check_otp(otp_id, [("ascii-1", "a"), ("ascii-255", "a" * 255), ("hangul-255", HANGUL * 85),
				                   ("mixed-255", HANGUL * 84 + "abc"), ("emoji-255", EMOJI * 63 + "abc")], True)
				check_otp(otp_id, [("ascii-256", "a" * 256), ("hangul-256", HANGUL * 85 + "a"),
				                   ("hangul-86-chars", HANGUL * 86), ("emoji-64-chars", EMOJI * 64),
				                   ("empty", ""), ("blank", " " + TAB + CRLF), ("nul", chr(0)),
				                   ("embedded-nul", "fixture" + chr(0) + "id"), ("none", None), ("number", 7)], False)
				missing = {**keys_in_use, **otp}
				del missing[otp_id]
				check("validate_operator_otp", missing, "missing-id", False)
				""");
	}

	@Test
	@DisplayName("D9 UNIT002: 운영자 OTP key는 canonical Base64 32 bytes만 허용하고 오류 원문을 노출하지 않는다")
	void operatorOtpCanonicalBase64() throws Exception {
		run(OPERATOR + """
				canonical = otp[otp_key]
				alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
				noncanonical = canonical[:-2] + alphabet[alphabet.index(canonical[-2]) + 1] + "="
				check_otp(otp_key, [("canonical-32", canonical)], True)
				check_otp(otp_key, [("decoded-" + str(size), base64.b64encode(bytes(range(size))).decode())
				                    for size in (0, 16, 31, 33)], False)
				check_otp(otp_key, [
				    ("bad-alphabet", "!" + canonical[1:]),
				    ("urlsafe", base64.urlsafe_b64encode(bytes([255]) * 32).decode()),
				    ("missing-pad", canonical[:-1]), ("extra-pad", canonical + "="),
				    ("double-pad", canonical[:-2] + "=="), ("inner-pad", canonical[:8] + "=" + canonical[9:]),
				    ("noncanonical-pad-bits", noncanonical),
				    ("leading-space", " " + canonical), ("trailing-space", canonical + " "),
				    ("inner-space", canonical[:8] + " " + canonical[8:]), ("trailing-lf", canonical + LF),
				    ("inner-crlf", canonical[:8] + CRLF + canonical[8:]),
				], False)
				missing = {**keys_in_use, **otp}
				del missing[otp_key]
				check("validate_operator_otp", missing, "missing-key", False)
				""");
	}

	@Test
	@DisplayName("D9 UNIT003: 운영자 OTP key가 push AES·push fingerprint·좌표 key와 같으면 각각 거부한다")
	void operatorOtpKeySeparation() throws Exception {
		run(OPERATOR + """
				check("validate_operator_otp", {**keys_in_use, **otp}, "distinct-keys", True)
				for field in ("QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_ENCRYPTION_KEY_BASE64",
				              "QELLO_NOTIFICATION_PUSH_TOKEN_FINGERPRINT_KEY_BASE64",
				              "QELLO_COORDINATE_CURRENT_KEY_BASE64"):
				    check("validate_operator_otp", {**keys_in_use, **otp, otp_key: keys_in_use[field]}, field, False)
				""");
	}

	@Test
	@DisplayName("GH436-UNIT001: 폐기 시드 할당 7종만 지우고 multiline·비관리 값을 보존하며 시드를 false 하나로 멱등 갱신한다")
	void operatorEnvironmentUpdate() throws Exception {
		run(OPERATOR + """
				retired = tuple("QELLO_AUTH_OPERATOR_SEED_" + name for name in (
				    "LOGIN_ID", "PASSWORD", "TOTP_SECRET", "NICKNAME", "COARSE_REGION_CODE", "LOCALE", "TIMEZONE"))
				assert set(otp) | set(constants) <= set(runtime["RUNTIME_KEYS"]), "runtime key missing"
				assert not set(retired) & set(runtime["RUNTIME_KEYS"]), "retired runtime key"
				first = {**otp, **constants}
				second = {**first, otp_id: "fixture-operator-otp-next",
				          otp_key: base64.b64encode(bytes(range(192, 224))).decode()}
				for candidate in (first, second):
				    check("validate_operator_otp", {**keys_in_use, **candidate}, "update-otp", True)
				unrelated = ("# fixture" + CRLF + "OTHER_OPERATOR='first" + CRLF +
				             "".join(key + "=inside-unrelated" + CRLF for key in retired) + "last'" + CRLF)
				preserved = unrelated + base_env.replace(LF, CRLF) + "UNMANAGED_SETTING='keep$value'" + CRLF
				original = preserved
				for key in retired + tuple(first):
				    original += (key + "=obsolete" + CRLF + "export " + key + "='duplicate'" + CRLF +
				                 "  " + key + " = stale" + CRLF)

				def rendered(update):
				    return "".join(key + "='" + value + "'" + LF for key, value in update.items())

				updated = runtime["update_env"](original, first)
				assert updated == preserved + rendered(first), "first update changed unrelated content"
				assert runtime["update_env"](updated, first) == updated, "first update is not idempotent"
				for key in retired + tuple(first):
				    assert updated.count(LF + key + "=") == 1, key + " assignment count"
				assert all(stale not in updated for stale in ("obsolete", "duplicate", "stale"))
				refreshed = runtime["update_env"](updated, second)
				assert refreshed == preserved + rendered(second), "second update changed unrelated content"
				assert runtime["update_env"](refreshed, second) == refreshed, "second update is not idempotent"
				""");
	}

	private static final String DOMAIN_MARKER = "qello-unit-d7";

	@Test
	@DisplayName("D7 UNIT001: TLS 도메인은 소문자 LDH 호스트명만 통과하고 오류와 출력에 입력 원문을 남기지 않는다")
	void tlsDomainValidation() throws Exception {
		String output = run("""
				marker = "%s"
				validate_domain = runtime["validate_domain"]
				def label(size):
				    return "a" * size
				host = "dev-api." + marker + ".example.test"
				accepted = [
				    host, "a.example.test", "xn--bcher-kva.example.test", "123." + marker + ".example.test",
				    "a-b.example.test", label(63) + ".example.test",
				    ".".join((label(63), label(63), label(63), label(61))),
				]
				assert len(accepted[-1]) == 253
				for value in accepted:
				    assert validate_domain(value) == value
				rejected = [
				    "Dev-Api." + marker + ".Example.Test", host.upper(), "dev-api." + marker + ".example.TEST",
				    host + ".", "*." + marker + ".example.test", "*.example.test",
				    "192.0.2.10", "203.0.113.7", "2001:db8::1", "[2001:db8::1]", "::1",
				    "", " ", "\\t", " " + host, host + " ", "dev api." + marker + ".example.test",
				    host + "\\n", host + "\\r", host + "\\r\\n", "\\n" + host, host[:8] + "\\n" + host[8:],
				    host + "{", "{" + host + "}", host + "}", "$" + host, "dev-api.${HOME}.example.test",
				    "{$QELLO_TLS_DOMAIN}", "'" + host + "'", '"' + host + '"', host + "'",
				    ".".join((label(63), label(63), label(63), label(62))),
				    label(64) + "." + marker + ".example.test",
				    "-" + host, "dev-api-." + marker + ".example.test", "dev-api.-" + marker + ".example.test",
				    "dev-api.." + marker + ".example.test", "." + host, "localhost", marker,
				    "dev-api." + marker + ".123", "dev_api." + marker + ".example.test",
				    "d" + chr(233) + "v-api." + marker + ".example.test", host + chr(0), chr(0),
				    host + ":443", host + "/actuator", "https://" + host,
				    marker + ".example.test\\n:80 {\\n\\treverse_proxy fixture.invalid:80\\n}",
				    None, 7, host.encode(), [host],
				]
				assert len(".".join((label(63), label(63), label(63), label(62)))) == 254
				for index, value in enumerate(rejected):
				    output = io.StringIO()
				    with redirect_stdout(output), redirect_stderr(output):
				        try:
				            validate_domain(value)
				        except ValueError as error:
				            assert error.args == (), "domain error carries arguments at " + str(index)
				            assert marker not in str(error) and marker not in repr(error)
				        else:
				            raise AssertionError("invalid domain accepted at " + str(index))
				    assert output.getvalue() == "", "domain validation wrote output at " + str(index)
				""".formatted(DOMAIN_MARKER));

		assertFalse(output.contains(DOMAIN_MARKER), "domain marker leaked to process output");
	}

	// D7 UNIT002 두 경로가 함께 쓰는 deploy() 가로채기 준비. %s는 DOMAIN_MARKER로 채운다.
	private static final String TLS_SEPARATION = """
			import os, re, tempfile
			marker = "%s"
			domain = "dev-api." + marker + ".example.test"
			parameter_keys = (
			    "QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_KEY_ID",
			    "QELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_ENCRYPTION_KEY_BASE64",
			    "QELLO_NOTIFICATION_PUSH_TOKEN_FINGERPRINT_KEY_BASE64",
			    "QELLO_NOTIFICATION_PUSH_FCM_PROJECT_ID",
			    "QELLO_NOTIFICATION_PUSH_FCM_CREDENTIAL_JSON",
			    "QELLO_COORDINATE_CURRENT_KEY_ID",
			    "QELLO_COORDINATE_CURRENT_KEY_BASE64",
			    "QELLO_OPERATOR_OTP_CURRENT_KEY_ID",
			    "QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64",
			)
			# app override에는 SSM 값 뒤에 시드 비활성 상수가 붙는다. constants는 OPERATOR 픽스처의 독립 기대값이다.
			runtime_keys = parameter_keys + tuple(constants)
			signing_key = "QELLO_AUTH_ACCESS_TOKEN_SECRET"
			lookup_keys = parameter_keys + (signing_key, "QELLO_DB_PASSWORD")
			suffixes = runtime["PARAMETER_SUFFIXES"]
			# deploy()가 실제로 만드는 SSM 이름과 .env 후보를 본다. 권한과 소유권 호출만 대체하고
			# 첫 stage_pair(검증 후보 기록)에서 멈춰 Docker·Compose·게시 단계에 닿지 않는다.
			os.geteuid = lambda: 0
			os.chown = lambda *args, **kwargs: None
			os.fchown = lambda *args, **kwargs: None
			class Stop(Exception):
			    pass
			secrets = {**values, **coordinate, **otp, signing_key: "fixture-auth-" + "a" * 32,
			           "QELLO_DB_PASSWORD": "fixture-db"}
			def exercise(settings, store):
			    sandbox = Path(tempfile.mkdtemp(dir=os.environ["HOME"]))
			    runtime["ROOT"] = sandbox / "root"
			    runtime["STATE"] = runtime["ROOT"] / ".runtime"
			    requested, captured = [], {}
			    def fake_ssm(region, name):
			        requested.append(name)
			        return store[name]
			    def capture(directory, pair):
			        captured.update(pair)
			        raise Stop()
			    runtime["ssm_value"] = fake_ssm
			    runtime["stage_pair"] = capture
			    output = io.StringIO()
			    with redirect_stdout(output), redirect_stderr(output):
			        status = runtime["deploy"](settings)
			    assert status == 1 and output.getvalue() == "[qello] runtime validate FAILED\\n", "unexpected stop"
			    assert not any((runtime["ROOT"] / name).exists()
			                   for name in (".env", "compose.push.yaml") + runtime["TLS_NAMES"])
			    return requested, captured
			def assert_separated(captured, expected_keys):
			    env, override = captured[".env"], captured["compose.push.yaml"]
			    env_keys = re.findall(r"^([A-Z0-9_]+)=", env, re.M)
			    assert env_keys == expected_keys, "env keys " + ",".join(env_keys)
			    assert all(key + "=" + runtime["dotenv"](value) + LF in env for key, value in constants.items())
			    override_keys = re.findall(r"^      ([A-Z0-9_]+): ", override, re.M)
			    assert override_keys == list(runtime_keys), "override keys " + ",".join(override_keys)
			    assert all(domain not in text and "QELLO_TLS_DOMAIN" not in text for text in (env, override))
			""";

	@Test
	@DisplayName("D7 UNIT002: tls-domain은 app .env 키 묶음과 분리되어 prefix 아래 한 이름으로 먼저 조회된다 (workflow 경로)")
	void tlsDomainParameterSeparation() throws Exception {
		String output = runTlsSeparation(
				"""
						assert runtime["PARAMETER_KEYS"] == lookup_keys and runtime["RUNTIME_KEYS"] == runtime_keys
						assert suffixes == (
						    "push-token-current-key-id", "push-token-current-encryption-key",
						    "push-token-fingerprint-key", "push-fcm-project-id", "push-fcm-credential-json",
						    "coordinate-current-key-id", "coordinate-current-key",
						    "operator-otp-current-key-id", "operator-otp-current-key",
						    "auth-token-secret",
						    "db-password",
						)
						assert all("tls" not in name.lower() and "domain" not in name.lower()
						           for name in runtime_keys + suffixes)
						assert not set(runtime["TLS_NAMES"]) & {".env", "compose.push.yaml"}
						prefix = "/fixture/test-server"
						workflow_store = {prefix + "/tls-domain": domain}
						workflow_store.update({prefix + "/" + suffix: secrets[key] for key, suffix in zip(lookup_keys, suffixes)})
						requested, captured = exercise(
						    {"region": "fixture-region", "image": "fixture.invalid/app:new", "prefix": prefix}, workflow_store)
						assert requested == [prefix + "/tls-domain"] + [prefix + "/" + suffix for suffix in suffixes]
						assert_separated(captured, list(lookup_keys) + list(constants) + ["APP_IMAGE"])
						""");

		assertFalse(output.contains(DOMAIN_MARKER), "domain marker leaked to process output");
	}

	@Test
	@DisplayName("D7 UNIT002: tls-domain은 app .env 키 묶음과 분리되어 부팅 설정이 지정한 한 이름으로 먼저 조회된다 (부팅 경로)")
	void tlsDomainBootParameterSeparation() throws Exception {
		String output = runTlsSeparation(
				"""
						parameters = {"QELLO_DB_PASSWORD": "/fixture/boot/db", "QELLO_AUTH_ACCESS_TOKEN_SECRET": "/fixture/boot/auth"}
						parameters.update({key: "/fixture/boot/" + key.lower() for key in parameter_keys})
						boot_store = {"/fixture/boot/tls": domain, "/fixture/boot/db": "fixture-db",
						              "/fixture/boot/auth": secrets[signing_key]}
						boot_store.update({"/fixture/boot/" + key.lower(): secrets[key] for key in parameter_keys})
						requested, captured = exercise({
						    "fresh": True, "region": "fixture-region", "image": "fixture.invalid/app:new",
						    "tls_domain_parameter": "/fixture/boot/tls", "defaults": {"QELLO_DB_NAME": "qello"},
						    "parameters": parameters,
						}, boot_store)
						assert requested == ["/fixture/boot/tls"] + list(parameters.values())
						assert_separated(captured, ["QELLO_DB_NAME"] + list(parameters) + list(constants) + ["APP_IMAGE"])
						""");

		assertFalse(output.contains(DOMAIN_MARKER), "domain marker leaked to process output");
	}

	private String runTlsSeparation(String scenario) throws Exception {
		return run(OPERATOR + (TLS_SEPARATION + scenario).formatted(DOMAIN_MARKER));
	}

	@Test
	@DisplayName("D7 UNIT003: dev internal-proxies 정규식은 edge subnet 안·동적 풀 밖의 Caddy 고정 주소 하나와만 맞는다")
	void edgeProxyAddressConsistency() throws Exception {
		String output = run(
				"""
						import ipaddress, re
						generated = runtime["tls_files"]("dev-api.%s.example.test", Path("/fixture/tls.env"))["compose.tls.yaml"]
						def single(pattern):
						    found = re.findall(pattern, generated, re.M)
						    assert len(found) == 1, "generated compose field count"
						    return found[0]
						assert single(r"^ +ipv4_address: (\\S+)$") == runtime["EDGE_CADDY"]
						assert single(r"^ +- subnet: (\\S+)$") == runtime["EDGE_SUBNET"]
						assert single(r"^ +ip_range: (\\S+)$") == runtime["EDGE_POOL"]
						subnet = ipaddress.ip_network(runtime["EDGE_SUBNET"])
						pool = ipaddress.ip_network(runtime["EDGE_POOL"])
						caddy = ipaddress.ip_address(runtime["EDGE_CADDY"])
						assert caddy in subnet and pool.subnet_of(subnet) and caddy not in pool
						# Docker는 subnet의 첫 host를 gateway로 쓴다. network·broadcast 주소도 컨테이너에 줄 수 없다.
						assert caddy not in (subnet.network_address, subnet.broadcast_address, next(subnet.hosts()))
						for docker_default in ("172.16.0.0/12", "192.168.0.0/16"):
						    assert not subnet.overlaps(ipaddress.ip_network(docker_default))
						print("EDGE_CADDY=" + str(caddy))
						print("EDGE_SUBNET_ADDRESSES=" + ",".join(str(address) for address in subnet))
						"""
						.formatted(DOMAIN_MARKER));
		Map<String, String> constants = new HashMap<>();
		output.lines().map(line -> line.split("=", 2)).forEach(pair -> constants.put(pair[0], pair[1]));
		String caddy = constants.get("EDGE_CADDY");
		List<String> others = new ArrayList<>(List.of(constants.get("EDGE_SUBNET_ADDRESSES").split(",")));
		assertTrue(others.remove(caddy), "Caddy address is outside the generated edge subnet list");
		others.addAll(List.of("10.255.250.20", "110.255.250.2", "127.0.0.1", "10.0.0.1", "172.16.0.1",
				"172.17.0.1", "192.168.0.1", caddy + "0", "1" + caddy, caddy.replace('.', 'x'), " " + caddy, ""));

		Binder dev = binderFor("application-dev.yml");
		assertEquals("native", dev.bind("server.forward-headers-strategy", String.class).get());
		Pattern internalProxies = Pattern.compile(
				dev.bind("server.tomcat.remoteip.internal-proxies", String.class).get());

		// Tomcat RemoteIpValve는 matches()로 비교한다. find()까지 막아 anchor 없는 정규식으로의 회귀도 잡는다.
		assertTrue(internalProxies.matcher(caddy).matches(), "internal-proxies does not match EDGE_CADDY");
		for (String address : others) {
			assertFalse(internalProxies.matcher(address).matches(), () -> "trusted unexpected address " + address);
			assertFalse(internalProxies.matcher(address).find(), () -> "unanchored match for " + address);
		}
	}

	// D-7 2단계: app은 호스트 루프백 8080 하나로만 게시해야 한다(SEC-D7-02). verify_tls에 넘기는
	// 설정은 effective()가 읽는 Compose config JSON과 같은 모양이다(target 정수, published 문자열).
	private static final String APP_PUBLISH = """
			import copy
			marker = "%s"
			domain = "dev-api." + marker + ".example.test"
			verify_tls = runtime["verify_tls"]
			root, data = runtime["ROOT"], runtime["CADDY_DATA"]
			def publish(host_ip, published, target=8080):
			    port = {"mode": "ingress", "target": target, "published": published, "protocol": "tcp"}
			    if host_ip is not None:
			        port["host_ip"] = host_ip
			    return port
			loopback = publish("127.0.0.1", "8080")
			base = {
			    "services": {
			        "app": {"image": "fixture.invalid/app:new", "networks": {"default": None, "edge": None},
			                "ports": [loopback]},
			        "caddy": {
			            "image": runtime["CADDY_IMAGE"], "environment": {"QELLO_TLS_DOMAIN": domain},
			            "ports": [publish(None, "443", 443)],
			            "volumes": [
			                {"type": "bind", "source": str(root / "Caddyfile"), "target": "/etc/caddy/Caddyfile",
			                 "read_only": True},
			                {"type": "bind", "source": str(data), "target": "/data"},
			            ],
			            "networks": {"edge": {"ipv4_address": runtime["EDGE_CADDY"]}},
			        },
			    },
			    "networks": {"edge": {"driver": "bridge", "ipam": {"config": [
			        {"subnet": runtime["EDGE_SUBNET"], "ip_range": runtime["EDGE_POOL"]}]}}},
			}
			""";

	@Test
	@DisplayName("GH424-UNIT002: verify_tls는 app 게시가 127.0.0.1:8080->8080/tcp 하나일 때만 통과하고 나머지는 원문 없이 거부한다")
	void verifyTlsRequiresLoopbackAppPublish() throws Exception {
		String output = run((APP_PUBLISH + """
				cases = [
				    ("a-loopback-only", [loopback], True),
				    ("b-loopback-plus-all", [loopback, publish("0.0.0.0", "8080")], False),
				    ("c-no-host-ip", [publish(None, "8080")], False),
				    ("d-all-addresses", [publish("0.0.0.0", "8080")], False),
				    ("e-no-publish", None, False),
				    ("f-loopback-other-port", [publish("127.0.0.1", "18080")], False),
				]
				for label, ports, accepted in cases:
				    config = copy.deepcopy(base)
				    if ports is None:
				        del config["services"]["app"]["ports"]
				    else:
				        config["services"]["app"]["ports"] = ports
				    output = io.StringIO()
				    with redirect_stdout(output), redirect_stderr(output):
				        try:
				            verify_tls(config, domain)
				        except ValueError as error:
				            assert not accepted, "rejected valid case " + label
				            assert error.args == (), "error carries arguments for " + label
				            assert marker not in str(error) and marker not in repr(error)
				        else:
				            assert accepted, "accepted invalid case " + label
				    assert output.getvalue() == "", "verify_tls wrote output for " + label
				    print("CASE " + label + " " + ("accepted" if accepted else "rejected"))
				""").formatted(DOMAIN_MARKER));

		assertEquals(6, output.lines().filter(line -> line.startsWith("CASE ")).count(), output);
		assertFalse(output.contains(DOMAIN_MARKER), "domain marker leaked to process output");
	}

	private static Binder binderFor(String resource) throws java.io.IOException {
		var documents = new YamlPropertySourceLoader().load(resource,
				new ClassPathResource(resource));
		MutablePropertySources sources = new MutablePropertySources();
		documents.forEach(sources::addLast);
		return new Binder(ConfigurationPropertySources.from(sources), new PropertySourcesPlaceholdersResolver(sources));
	}

	private String run(String scenario) throws Exception {
		Path output = temporary.resolve("python-output");
		ProcessBuilder builder = new ProcessBuilder("python3", "-c", RUNTIME + scenario);
		String path = builder.environment().get("PATH");
		builder.environment().clear();
		builder.environment().put("PATH", path);
		builder.environment().put("HOME", temporary.toString());
		Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
		try {
			assertEquals(0, process.onExit().get(90, TimeUnit.SECONDS).exitValue(), () -> {
				try {
					return Files.readString(output);
				} catch (java.io.IOException exception) {
					throw new java.io.UncheckedIOException(exception);
				}
			});
		} finally {
			process.descendants().forEach(ProcessHandle::destroyForcibly);
			process.destroyForcibly();
		}
		return Files.readString(output);
	}
}
