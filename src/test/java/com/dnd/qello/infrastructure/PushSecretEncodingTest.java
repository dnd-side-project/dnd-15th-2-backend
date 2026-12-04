package com.dnd.qello.infrastructure;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

	// 운영자 환경변수 이름과 1단계 시드 상수는 앱 계약(D-9)에서 독립적으로 정한 기대값이다.
	// runtime 목록을 기대값으로 쓰면 목록에서 하나가 빠져도 테스트가 통과하므로 여기서 다시 적는다.
	private static final String OPERATOR = """
			otp_id = "QELLO_OPERATOR_OTP_CURRENT_KEY_ID"
			otp_key = "QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64"
			login = "QELLO_AUTH_OPERATOR_SEED_LOGIN_ID"
			phrase = "QELLO_AUTH_OPERATOR_SEED_PASSWORD"
			totp = "QELLO_AUTH_OPERATOR_SEED_TOTP_SECRET"
			constants = {
			    "QELLO_AUTH_OPERATOR_SEED_ENABLED": "false",
			    "QELLO_AUTH_OPERATOR_SEED_NICKNAME": "qello-operator",
			    "QELLO_AUTH_OPERATOR_SEED_COARSE_REGION_CODE": "KR",
			    "QELLO_AUTH_OPERATOR_SEED_LOCALE": "ko-KR",
			    "QELLO_AUTH_OPERATOR_SEED_TIMEZONE": "Asia/Seoul",
			}
			otp = {otp_id: "fixture-operator-otp",
			       otp_key: base64.b64encode(bytes(range(128, 160))).decode()}
			seed = {login: "fixture.operator", phrase: "Fixture-Pass1!",
			        totp: base64.b32encode(bytes(range(160, 180))).decode()}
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

			def check_seed(field, cases, accepted):
			    for label, value in cases:
			        check("validate_operator_seed", {**seed, field: value}, label, accepted)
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
	@DisplayName("D9 UNIT004: 시드 login ID는 앞뒤 공백 없는 소문자 50자(UTF-16 단위) 이하만 허용한다")
	void operatorSeedLoginId() throws Exception {
		run(OPERATOR + """
				check_seed(login, [("lower-50", "a" * 50), ("dotted", "fixture.operator"),
				                   ("hangul-50", HANGUL * 50), ("emoji-50-units", EMOJI * 25)], True)
				check_seed(login, [("upper", "Fixture.operator"), ("leading-space", " fixture.operator"),
				                   ("trailing-space", "fixture.operator "), ("leading-tab", TAB + "fixture.operator"),
				                   ("lower-51", "a" * 51), ("emoji-52-units", EMOJI * 26),
				                   ("empty", ""), ("blank", " ")], False)
				""");
	}

	@Test
	@DisplayName("D9 UNIT005: 시드 비밀번호를 OperatorPasswordPolicy와 같은 문자·길이·종류 경계로 검증한다")
	void operatorSeedPasswordPolicy() throws Exception {
		run(OPERATOR + """
				check_seed(phrase, [("three-types-8", "Abcdefg1"), ("two-types-10", "abcdefghi1"),
				                    ("ascii-72", "Aa1!" + "a" * 68), ("space-special-10", "abcd efghi"),
				                    ("contains-login", "FIXTURE.OPERATOR1")], True)
				check_seed(phrase, [("non-ascii", "Abcdefg1" + HANGUL), ("control", "Abcdefg1" + TAB),
				                    ("ascii-73", "Aa1!" + "a" * 69), ("login-ignoring-case", "FIXTURE.OPERATOR"),
				                    ("one-type-lower", "abcdefghijklmnop"), ("one-type-special", "!" * 12),
				                    ("two-types-9", "abcdefgh1"), ("three-types-7", "Abcdef1"),
				                    ("four-types-7", "Abcde1!")], False)
				""");
	}

	@Test
	@DisplayName("D9 UNIT006: 시드 TOTP secret은 20 bytes 이상 Base32만 허용하고 끝 padding과 대소문자는 무시한다")
	void operatorSeedTotpSecret() throws Exception {
		run(OPERATOR + """
				t19, t20, t21 = (base64.b32encode(bytes(range(160, 160 + size))).decode() for size in (19, 20, 21))
				assert t19.endswith("=") and not t20.endswith("=") and t21.endswith("=")
				check_seed(totp, [("bytes-20", t20), ("lower-20", t20.lower()), ("padded-21", t21),
				                  ("unpadded-21", t21.rstrip("=")), ("lower-21", t21.lower())], True)
				check_seed(totp, [("padded-19", t19), ("unpadded-19", t19.rstrip("=")), ("lower-19", t19.lower()),
				                  ("digit-0", t20[:5] + "0" + t20[6:]), ("digit-1", t20[:5] + "1" + t20[6:]),
				                  ("digit-8", t20[:5] + "8" + t20[6:]), ("inner-space", t20[:5] + " " + t20[6:]),
				                  ("leading-space", " " + t20), ("trailing-space", t20 + " "),
				                  ("inner-pad", t20[:16] + "=" + t20[16:]), ("pad-only", "=" * 8)], False)
				""");
	}

	@Test
	@DisplayName("D9 UNIT007: 운영자 비밀·시드 상수의 중복 할당만 교체하고 CRLF·무관한 multiline을 보존하며 멱등 갱신한다")
	void operatorEnvironmentUpdate() throws Exception {
		run(OPERATOR + """
				assert runtime["OPERATOR_SEED_CONSTANTS"] == constants, "seed constants differ from D-9 stage 1"
				assert set(otp) | set(seed) | set(constants) <= set(runtime["RUNTIME_KEYS"]), "runtime key missing"
				first = {**otp, **seed, phrase: "Fixture$Pass'1" + chr(92), **constants}
				second = {**first, otp_id: "fixture-operator-otp-next",
				          otp_key: base64.b64encode(bytes(range(192, 224))).decode(),
				          login: "fixture.operator.next", phrase: "Next-Pass2'$$",
				          totp: base64.b32encode(bytes(range(200, 225))).decode()}
				for candidate in (first, second):
				    check("validate_operator_otp", {**keys_in_use, **candidate}, "update-otp", True)
				    check("validate_operator_seed", candidate, "update-seed", True)
				unrelated = ("# fixture" + CRLF + "OTHER_OPERATOR='first" + CRLF + phrase + "=inside-unrelated" +
				             CRLF + totp + "=inside-unrelated" + CRLF + "last'" + CRLF)
				preserved = unrelated + base_env.replace(LF, CRLF)
				original = preserved
				for key in first:
				    original += (key + "=obsolete" + CRLF + "export " + key + "='duplicate'" + CRLF +
				                 "  " + key + " = stale" + CRLF)

				def rendered(update):
				    return "".join(key + "=" + runtime["dotenv"](value) + LF for key, value in update.items())

				updated = runtime["update_env"](original, first)
				assert updated == preserved + rendered(first), "first update changed unrelated content"
				assert runtime["update_env"](updated, first) == updated, "first update is not idempotent"
				for key in first:
				    expected_count = 2 if key in (phrase, totp) else 1
				    assert updated.count(LF + key + "=") == expected_count, key + " assignment count"
				assert all(stale not in updated for stale in ("obsolete", "duplicate", "stale"))
				refreshed = runtime["update_env"](updated, second)
				assert refreshed == preserved + rendered(second), "second update changed unrelated content"
				assert runtime["update_env"](refreshed, second) == refreshed, "second update is not idempotent"
				""");
	}

	private void run(String scenario) throws Exception {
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
	}
}
