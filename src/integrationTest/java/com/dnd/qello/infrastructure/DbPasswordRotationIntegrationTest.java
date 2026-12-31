package com.dnd.qello.infrastructure;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

/**
 * <pre>
 * Created at: 2026-12-31T14:54:27+09:00
 * Source scenario: TEST-PLAN-GH-429-DB-PASSWORD-DB-01, DB-02
 * Source scenario: TEST-PLAN-GH-429-DB-PASSWORD-INT-01, INT-03, INT-04, REG-01, TF-01
 * </pre>
 */
@Tag("deployment")
class DbPasswordRotationIntegrationTest {

	@TempDir
	Path temporary;

	private static final String DB_ROTATION = """
			db_key = "QELLO_DB_PASSWORD"
			old = "old-fixture$'!\\\\tail"
			new = "Fixture-DB_Rotation-0123456789ABCDEF"

			def db_fixture(name):
			    host = Sandbox(name)
			    path = host.root / ".env"
			    path.write_text(path.read_text().replace("fixture-db", namespace["dotenv"](old)))
			    host.control["parameters"]["db-password"] = old
			    host.control["db_fixture"] = {"old": old, "new": new}
			    host.control["track_app"] = True
			    host.secret_sentinels.extend((old, new))
			    (host.root / "db-role").write_text("old")
			    success(host.deploy(image_a))
			    assert host.effective()["services"]["app"]["environment"][db_key] == old
			    assert not any(event[0] == "db" for event in host.events())
			    host.control["parameters"]["db-password"] = new
			    return host

			def role_and_files(host, label):
			    assert (host.root / "db-role").read_text() == label
			    actual = host.effective()["services"]
			    expected = host.control["db_fixture"][label]
			    assert actual["app"]["environment"][db_key] == expected
			    assert actual["db"]["environment"]["POSTGRES_PASSWORD"] == expected

			def runtime_state(host, name):
			    return host.root / ".runtime" / (name + ".json")
			""";

	@Test
	@DisplayName("D-14 REG-01: 최대 배포 메타데이터의 gzip 본체가 16 KiB 이하이다")
	void dbRotationFitsCompressedUserDataLimit() throws Exception {
		run("""
				fixture = Sandbox("maximum-metadata", existing=False)
				boot_source(fixture, max_metadata=True)
				""");
	}

	@Test
	@DisplayName("D-14 INT-01 / TF-01: 값이 달라질 때만 형식을 검사하고 동기화 후 DB를 교체한다")
	void dbRotationPersistsPairsBeforeChangingRole() throws Exception {
		run(DB_ROTATION + """
				host = db_fixture("db-rotation")
				before = host.pair()
				for candidate, stage in (("short-fixture", "validate"), (None, "secrets")):
				    host.control["parameters"]["db-password"] = candidate
				    failure(host.deploy(), stage)
				    assert host.pair() == before and not runtime_state(host, "pending").exists()
				host.control["parameters"]["db-password"] = new
				host.control["parameters"]["tls-domain"] = "other.example.test"
				failure(host.deploy(), "validate")
				assert host.pair() == before and not runtime_state(host, "pending").exists()
				host.control["parameters"]["tls-domain"] = fixture_domain
				host.control["db_config_drift"] = True
				failure(host.deploy(), "validate")
				assert host.pair() == before and not runtime_state(host, "pending").exists()
				host.control.pop("db_config_drift")
				runtime_state(host, "previous").write_text(json.dumps(before))
				offset = len(host.events())
				success(host.deploy())
				role_and_files(host, "new")
				events = host.events()[offset:]
				sequence = [
				    ["db", "tcp", "old"], ["db", "tcp", "new"], ["fsync", "state", False],
				    ["fsync", "live", True], ["db", "alter", "new"], ["db", "tcp", "new"],
				    ["db", "tcp", "old"], ["unlink", "previous.json"], ["unlink", "pending.json"],
				    ["fsync", "state", True],
				]
				positions = [events.index(event) if i != 5 else len(events) - 1 - events[::-1].index(event)
				             for i, event in enumerate(sequence)]
				positions[6] = len(events) - 1 - events[::-1].index(sequence[6])
				assert positions == sorted(positions)
				app = next(i for i, event in enumerate(events) if "up" in event and event[-1] == "app")
				health = next(i for i, event in enumerate(events) if event[0] == "curl" and "--resolve" not in event)
				assert positions[4] < app < health < positions[5]
				assert not runtime_state(host, "previous").exists()
				assert not runtime_state(host, "pending").exists()
				success(host.deploy(image_c))
				assert host.backup()[".env"].find(new) >= 0
				role_and_files(host, "new")
				assert sum(event[:2] == ["db", "alter"] for event in host.events()) == 1
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("D-14 TF-01 / REG-01: 전달 불가 O와 경합은 교체를 막고 A+B 정리는 DB 교체를 유지한다")
	void dbRotationChecksLegacyInputAndPreservesRotationCleanup() throws Exception {
		run(DB_ROTATION
				+ """
						host = db_fixture("db-legacy-input")
						path = host.root / ".env"
						content = path.read_text()
						unavailable = "legacy\\nline-break"
						path.write_text(namespace["update_env"](content, {db_key: unavailable}))
						host.control["parameters"]["db-password"] = unavailable
						success(host.deploy(image_a))
						assert host.effective()["services"]["app"]["environment"][db_key] == unavailable
						host.control["parameters"]["db-password"] = new
						before = host.pair()
						failure(host.deploy(), "validate")
						assert host.pair() == before and not runtime_state(host, "pending").exists()
						path.write_text(content)
						with (host.root / ".runtime/lock").open("a") as lock:
						    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
						    failure(host.deploy(), "prepare")
						assert not any(event[0] == "db" for event in host.events())
						host.control["parameters"][signing_suffix] = "FIXTURE_D14_CHANGED_SIGNING_" + "x" * 16
						runtime_state(host, "previous").write_text(json.dumps(host.pair()))
						success(host.deploy())
						role_and_files(host, "new")
						assert host.effective()["services"]["app"]["environment"][signing_key] == host.control["parameters"][signing_suffix]
						assert not runtime_state(host, "previous").exists()
						assert not runtime_state(host, "pending").exists()
						""");
	}

	@Test
	@DisplayName("D-14 INT-03: 커밋 전 중단은 원래 SHA로만 복구하고 커밋 이후 TLS 실패는 N을 유지한다")
	void dbRotationRecoversInterruptedPublication() throws Exception {
		run(DB_ROTATION + """
				host = db_fixture("db-interrupted")
				original = host.pair()
				original_app = (host.root / "app-fingerprint").read_text()
				host.control["crash_after_rename"] = "next/.env"
				assert host.deploy().returncode == 91 and host.pair() != original
				pending = runtime_state(host, "pending")
				assert pending.exists()
				mixed = host.pair()
				host.control.pop("crash_after_rename")
				failure(host.deploy(), "recovery")
				failure(host.deploy(image_c, rollback=True), "recovery")
				assert host.pair() == mixed and pending.exists()
				assert host.deploy(image_a, rollback=True).returncode == 1
				role_and_files(host, "old")
				assert host.pair() == original and not pending.exists()
				assert (host.root / "app-fingerprint").read_text() == original_app
				previous = runtime_state(host, "previous")
				host.plan_probes(default="fail")
				failure(host.deploy(), "tls")
				role_and_files(host, "new")
				assert not pending.exists() and not previous.exists()
				previous.write_text(json.dumps(original))
				assert host.deploy(image_a, rollback=True).returncode == 1
				role_and_files(host, "new")
				""");
	}

	private static final String DB_FAILURES = DB_ROTATION + """
			host = db_fixture("db-failure")
			original_app = (host.root / "app-fingerprint").read_text()
			pending = runtime_state(host, "pending")
			host.control["fsync_failure"] = "live"
			result = host.deploy()
			assert result.returncode == 1 and "cleanup" in result.stderr
			assert not any(event[:2] == ["db", "alter"] for event in host.events())
			host.control.pop("fsync_failure")
			assert pending.exists() and host.deploy(image_a, rollback=True).returncode == 1
			role_and_files(host, "old")
			for fault in ("db_probe_accept", "db_probe_error"):
			    host.control[fault] = ["new", "old"]
			    result = host.deploy()
			    assert result.returncode == 1 and "recovery REQUIRED" in result.stderr and pending.exists()
			    role_and_files(host, "new")
			    host.control.pop(fault)
			    assert host.deploy(image_a, rollback=True).returncode == 1
			    role_and_files(host, "old")
			    assert not pending.exists()
			    assert (host.root / "app-fingerprint").read_text() == original_app
			host.control["alter_timeout"] = "new"
			result = host.deploy()
			assert result.returncode == 1 and "recovery REQUIRED" in result.stderr and pending.exists()
			assert (host.root / "db-role").read_text() == "new"
			assert (host.root / "app-fingerprint").read_text() == original_app
			host.control.pop("alter_timeout")
			assert host.deploy(image_a, rollback=True).returncode == 1
			role_and_files(host, "old")
			host.control["db_app_timeout"] = True
			result = host.deploy()
			assert result.returncode == 1 and "recovery REQUIRED" in result.stderr and pending.exists()
			role_and_files(host, "new")
			host.control.pop("db_app_timeout")
			assert host.deploy(image_a, rollback=True).returncode == 1
			role_and_files(host, "old")
			host.control["db_new_health_failure"] = True
			failure(host.deploy(), "health")
			role_and_files(host, "old")
			assert not pending.exists() and (host.root / "app-fingerprint").read_text() == original_app
			host.control["alter_timeout"] = "old"
			result = host.deploy()
			assert result.returncode == 1 and "recovery REQUIRED" in result.stderr and pending.exists()
			assert (host.root / "db-role").read_text() == "old"
			host.control.pop("alter_timeout")
			host.control.pop("db_new_health_failure")
			assert host.deploy(image_a, rollback=True).returncode == 1
			role_and_files(host, "old")
			host.control["fsync_failure"] = "state"
			result = host.deploy()
			assert result.returncode == 1 and "cleanup" in result.stderr and "complete OK" not in result.stdout
			assert "recovery REQUIRED" in result.stderr
			role_and_files(host, "new")
			""";

	@Test
	@DisplayName("D-14 INT-03 / INT-04: 디렉터리 동기화·인증·ALTER 응답 오류는 성공으로 처리하지 않는다")
	void dbRotationFailsClosedAndKeepsRecoveryEvidence() throws Exception {
		run(DB_FAILURES);
	}

	@Test
	@DisplayName("D-14 INT-03: 종료 코드가 보고된 ALTER와 앱 시작 실패는 이전 구성을 자동 복구한다")
	void dbRotationCompensatesCompletedChildFailure() throws Exception {
		run(DB_ROTATION + """
				host = db_fixture("db-completed-failure")
				original = host.pair()
				original_app = (host.root / "app-fingerprint").read_text()
				previous = runtime_state(host, "previous")
				previous.write_text(json.dumps(original))
				for control, value, stage, roles in (
				    ("alter_failure", ["new", "before"], "db alter", ["new"]),
				    ("alter_failure", ["new", "after"], "db alter", ["new", "old"]),
				    ("db_app_start_failure", True, "start", ["new", "old"]),
				):
				    offset = len(host.events())
				    host.control[control] = value
				    result = host.deploy()
				    failure(result, stage)
				    assert "recovery REQUIRED" not in result.stderr
				    role_and_files(host, "old")
				    assert host.pair() == original
				    assert (host.root / "app-fingerprint").read_text() == original_app
				    assert host.backup() == original and not runtime_state(host, "pending").exists()
				    assert [event[2] for event in host.events()[offset:] if event[:2] == ["db", "alter"]] == roles
				    host.control.pop(control)
				""");
	}

	private static final String PINNED_POSTGIS = DB_ROTATION
			+ """
					import shlex, time, uuid

					directory = temporary / "postgis"
					directory.mkdir()
					(directory / ".env").touch()
					original = template.split("<<'COMPOSEEOF'\\n", 1)[1].split("\\nCOMPOSEEOF", 1)[0]
					pinned = yaml.safe_load(original)["services"]["db"]
					project = "qello-rotation-" + uuid.uuid4().hex[:12]
					(directory / "compose.yaml").write_text(yaml.safe_dump({
					    "name": project,
					    "volumes": {"test-data": {}},
					    "networks": {"default": {"internal": True}},
					    "services": {
					        "db": {
					            "image": pinned["image"], "platform": pinned["platform"],
					            "environment": {"POSTGRES_USER": "qello", "POSTGRES_DB": "qello",
					                            "POSTGRES_HOST_AUTH_METHOD": "trust"},
					            "volumes": ["test-data:/var/lib/postgresql/data"],
					            "healthcheck": {"test": ["CMD", "pg_isready", "-h", "127.0.0.1"],
					                            "interval": "1s", "timeout": "2s", "retries": 60}},
					        "client": {"image": pinned["image"], "platform": pinned["platform"],
					                   "entrypoint": ["sleep", "600"]}}}))
					namespace["ROOT"] = directory
					namespace["compose"].__defaults__ = (directory,)
					namespace["CLEAN_ENV"]["PATH"] = os.environ["PATH"]
					namespace["CLEAN_ENV"]["HOME"] = os.environ["HOME"]
					target = ("qello", "qello")
					compose = [*compose_command, "-f", str(directory / "compose.yaml")]
					session = namespace["db_session"]
					command = namespace["db_command"]

					def proc(args, data=None, timeout=30):
					    return subprocess.run(args, input=data, capture_output=True, timeout=timeout)

					def checked(args, description, data=None, timeout=30):
					    outcome = proc(args, data, timeout)
					    assert outcome.returncode == 0, description
					    return outcome.stdout.strip()

					def sql(statement, service="db", host="/var/run/postgresql"):
					    return checked([*compose, "exec", "-T", service, "psql", "-XwAt", "-h", host,
					                    "-U", "qello", "-d", "qello", "-c", statement], "fixture SQL failed")

					def hba(host_rules, socket="trust"):
					    rules = "local all all " + socket + "\\n" + host_rules
					    checked([*compose, "exec", "-T", "db", "sh", "-ec", 'cat > "$PGDATA/pg_hba.conf"'],
					            "HBA fixture write failed", rules.encode())
					    assert sql("SELECT pg_reload_conf()") == b"t"

					def fixture_hba_preflight(db_ip, app_ip):
					    if sql("SELECT count(*) FROM pg_hba_file_rules WHERE error IS NOT NULL") != b"0":
					        return False
					    rows = sql("SELECT rule_number, address, auth_method FROM pg_hba_file_rules "
					               "WHERE type = 'host' AND error IS NULL ORDER BY rule_number").decode().splitlines()
					    parsed = [row.split("|") for row in rows]
					    first = [next((number, method) for number, address, method in parsed
					                  if address in (source, "all")) for source in (db_ip, app_ip)]
					    return first[0] == first[1] and all(method == "scram-sha-256" for _, _, method in parsed)

					def rejected(call):
					    try:
					        call()
					    except (ValueError, subprocess.SubprocessError):
					        return
					    raise AssertionError("unexpected successful DB operation")

					try:
					    checked([*compose, "up", "-d", "--wait", "--wait-timeout", "90"], "fixture startup failed",
					            timeout=110)
					    cid = checked([*compose, "ps", "-q", "db"], "fixture container is missing")
					    assert session(directory, target, "socket")
					    assert session(directory, target, "alter", old)
					    db_ip = sql("SELECT inet_server_addr()", host="db").decode()
					    app_ip = sql("SELECT inet_client_addr()", "client", "db").decode()
					    assert ipaddress.ip_address(db_ip) != ipaddress.ip_address(app_ip)
					    hba(f"host all all {db_ip}/32 scram-sha-256\\nhost all all {app_ip}/32 trust\\n")
					    deadline = time.monotonic() + 10
					    while session(directory, target, "tcp", new):
					        assert time.monotonic() < deadline, "fixture did not load HBA"
					        time.sleep(0.1)
					    client = [*compose, "exec", "-T", "client", "psql", "-XWAt", "-h", "db",
					              "-U", "qello", "-d", "qello", "-c", "SELECT 1"]
					    assert checked(client, "unexpected application route", (new + "\\n").encode()) == b"1"
					    assert not fixture_hba_preflight(db_ip, app_ip), "OPS preflight must stop before ALTER"
					    assert session(directory, target, "tcp", old) and not session(directory, target, "tcp", new)
					    scram_only = "host all all all scram-sha-256\\n"
					    hba(scram_only)
					    assert fixture_hba_preflight(db_ip, app_ip)
					    assert session(directory, target, "tcp", old)
					    assert not session(directory, target, "tcp", new)
					    sql("ALTER SYSTEM SET password_encryption = 'md5'")
					    assert sql("SELECT pg_reload_conf()") == b"t"
					    deadline = time.monotonic() + 10
					    while sql("SHOW password_encryption") != b"md5":
					        assert time.monotonic() < deadline, "fixture did not load the MD5 default"
					        time.sleep(0.1)
					    unpinned = [arg.replace(" -c password_encryption=scram-sha-256", "")
					                for arg in command(directory, target, True)]
					    for candidate in (new, old):
					        assert proc(unpinned + ["-c", chr(92) + "password"],
					                    ((candidate + "\\n") * 2).encode()).returncode == 0
					        assert not session(directory, target, "tcp", candidate), "MD5 control unexpectedly authenticated"
					    assert session(directory, target, "alter", old)
					    assert session(directory, target, "tcp", old), "rotation session inherited the MD5 default"
					    sql("CREATE TABLE rotation_fixture AS SELECT 429 AS marker")
					    open_conn = [*compose, "exec", "-T", "db", "psql", "-XWAt", "-h", "db", "-U", "qello", "-d", "qello"]
					    with subprocess.Popen(open_conn, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
					                          stderr=subprocess.PIPE) as open_session:
					        open_session.stdin.write((old + "\\nSELECT pg_backend_pid();\\n").encode())
					        open_session.stdin.flush()
					        pid = open_session.stdout.readline().strip()
					        assert pid.isdigit()
					        alter = command(directory, target, True) + ["-c", chr(92) + "password"]
					        assert proc(alter, (old + "\\n" + new + "\\n").encode()).returncode != 0
					        assert session(directory, target, "tcp", old)
					        assert session(directory, target, "alter", new)
					        assert session(directory, target, "tcp", new)
					        assert not session(directory, target, "tcp", old)
					        open_session.stdin.write(b"SELECT pg_backend_pid(); SELECT marker FROM rotation_fixture;\\n")
					        open_session.stdin.flush()
					        assert open_session.stdout.readline().strip() == pid
					        assert open_session.stdout.readline().strip() == b"429"
					        open_session.stdin.close()
					        assert open_session.wait(timeout=5) == 0
					    assert session(directory, target, "alter", old)
					    assert session(directory, target, "tcp", old)
					    assert not session(directory, target, "tcp", new)
					    assert checked([*compose, "ps", "-q", "db"], "fixture container is missing") == cid
					    assert sql("SELECT marker FROM rotation_fixture") == b"429"

					    log_cmd = [*compose, "logs", "--no-color", "db"]
					    marker = b"SYNTHETIC_429_LOG_POSITIVE"
					    failure_sql = b"ALTER ROLE nonexistent PASSWORD '" + marker + b"';\\n"
					    default = [*compose, "exec", "-T", "db", "psql", "-Xw", "-U", "qello", "-d", "qello"]
					    assert proc(default + ["-v", "ON_ERROR_STOP=1"], failure_sql).returncode != 0
					    log_before = checked(log_cmd, "fixture log read failed")
					    assert marker in log_before, "unprotected statement was not observed"
					    protected = proc(command(directory, target, True) + ["-v", "ON_ERROR_STOP=1"], failure_sql)
					    assert protected.returncode != 0 and marker not in protected.stdout + protected.stderr
					    assert session(directory, target, "alter", new)
					    assert session(directory, target, "alter", old)
					    log_after = checked(log_cmd, "fixture log read failed")
					    assert log_after.startswith(log_before)
					    assert all(secret not in log_after[len(log_before):]
					               for secret in (marker, old.encode(), new.encode(), b"SCRAM-SHA-256$"))

					    hba(scram_only, socket="scram-sha-256")
					    fallback = 'export HOME=/tmp/d14-credentials; export PGPASSWORD=' + shlex.quote(old) + '\\n'
					    fallback += 'export PGPASSFILE="$HOME/.pgpass" PGSERVICE=local PGSERVICEFILE="$HOME/service"\\n'
					    prepare = ('umask 077; mkdir -p /tmp/d14-credentials; cd /tmp/d14-credentials; '
					               'cat > input; head -n 2 input > env; sed -n "3p" input > .pgpass; '
					               'tail -n +4 input > service; rm input')
					    fallback += "*:*:qello:qello:" + old.replace(chr(92), chr(92)*2) + "\\n[local]\\nhost=db\\n"
					    checked([*compose, "exec", "-T", "db", "sh", "-ec", prepare], "fallback fixture setup failed",
					            fallback.encode())
					    control = [*compose, "exec", "-T", "db", "sh", "-ec",
					               '. /tmp/d14-credentials/env; exec psql -XwAt -h /var/run/postgresql -U qello -d qello -c "SELECT 1"']
					    assert checked(control, "password-fallback positive control failed") == b"1"
					    real = namespace["db_command"]
					    def inherited(directory, target, socket):
					        args = real(directory, target, socket)
					        index = args.index("exec") + 3
					        return (args[:index] + ["sh", "-ec", '. /tmp/d14-credentials/env; exec "$@"', "fixture"]
					                + args[index:])
					    namespace["db_command"] = inherited
					    for operation, password in (("socket", None), ("alter", new), ("alter", old)):
					        rejected(lambda: session(directory, target, operation, password))
					    assert session(directory, target, "tcp", old)
					    assert not session(directory, target, "tcp", new)
					finally:
					    checked([*compose, "down", "-v", "--remove-orphans"], "fixture cleanup failed")
					""";

	@Test
	@DisplayName("D-14 DB-01 / DB-02: 고정 PostGIS의 MD5 기본값에도 SCRAM 교체·복구와 비노출을 확인한다")
	@ResourceLock(Resources.GLOBAL)
	void dbRotationAuthenticatesAgainstPinnedPostgis() throws Exception {
		run(PINNED_POSTGIS);
	}

	private void run(String scenario) throws Exception {
		PushSecretDeploymentIntegrationTest.runPython(temporary,
				PushSecretDeploymentIntegrationTest.SANDBOX + scenario);
	}
}
