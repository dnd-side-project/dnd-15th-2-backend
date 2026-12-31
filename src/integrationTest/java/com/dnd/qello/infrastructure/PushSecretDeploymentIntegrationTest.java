package com.dnd.qello.infrastructure;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * <pre>
 * Created at: 2026-11-20T11:03:20Z
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-001
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-002
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-003
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-004
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-005
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-006
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-007
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-008
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-009
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-010
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-011
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-012
 * Source scenario: TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY-INT-013
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-001
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-002
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-003
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-004
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-005
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-006
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-007
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-008
 * Source scenario: TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY-INT-009
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-001
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-002
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-003
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-004
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-005
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-006
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-007
 * Source scenario: TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-001
 * Source scenario: TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-002
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-001 through INT-008, INT-011 (added 2026-12-04T04:05:29+0900)
 * Source scenario: TEST-PLAN-GH-424-CLOSE-PLAINTEXT-8080-INT-001 through INT-006 (added 2026-12-23T01:04:31+09:00)
 * Source scenario: TEST-PLAN-GH-428-OPERATOR-SEED-ACTIVATION-INT-001 through INT-003
 * D-12 A scenarios added at: 2026-12-23T13:01:42Z
 * Source scenario: TEST-PLAN-GH-429-AUTH-FCM-ROTATION-INT-001 through INT-008
 * D-13 scenarios added at: 2026-12-24T01:53:17+09:00
 * Source scenario: TEST-PLAN-GH-436-SEED-OFF-INT-001 through INT-008
 * Source scenario: TEST-PLAN-GH-436-SEED-OFF-TF-002 (I)
 * Source scenario: TEST-PLAN-GH-458-TLS-INT-001 through INT-004 (added 2026-12-29T17:04:56+09:00)
 * Source scenario: TEST-PLAN-GH-462-MOUNT-INT-001 through INT-004 (added 2026-12-29T19:17:23+09:00)
 * Source scenario: TEST-PLAN-GH-468-EDGE-INT-001, INT-002, INT-004 (added 2026-12-29T21:19:33+09:00)
 * D-14 scenarios added at: 2026-12-31T14:40:45+09:00
 * Source scenario: TEST-PLAN-GH-429-DB-PASSWORD-REG-01
 * </pre>
 */
@Tag("deployment")
class PushSecretDeploymentIntegrationTest {

	@TempDir
	Path temporary;

	// 별도 helper 파일 없이 실제 호스트 프로세스와 workflow 전달을 같은 격리 경계에서 실행한다.
	static final String SANDBOX = """
			import ast, base64, copy, fcntl, gzip, hashlib, ipaddress, json, os, re, shutil, stat, subprocess, sys, textwrap
			from pathlib import Path
			import yaml

			repository = Path.cwd()
			temporary = Path(sys.argv[1])
			template_path = repository / "infra/modules/app-server/user_data.sh.tftpl"
			template = template_path.read_text()
			runtime = template.split("# BEGIN QELLO RUNTIME\\n", 1)[1].split("# END QELLO RUNTIME\\n", 1)[0]
			namespace = {}
			exec(compile(ast.parse(runtime), "<runtime-definitions>", "exec"), namespace)
			keys = namespace["PUSH_KEYS"]
			suffixes = namespace["SUFFIXES"]
			tls_names = namespace["TLS_NAMES"]
			# 합성 도메인만 쓴다(#394). 실제 도메인은 저장소에 두지 않는다.
			fixture_domain = "qello-394-fixture.example.test"
			coordinate_id = "QELLO_COORDINATE_CURRENT_KEY_ID"
			coordinate_key = "QELLO_COORDINATE_CURRENT_KEY_BASE64"
			# 운영자 이름은 앱 계약에서 독립적으로 정의한다. runtime 목록에서 하나가 빠져도 통과하지 않게 한다.
			operator_keys = ("QELLO_OPERATOR_OTP_CURRENT_KEY_ID", "QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64")
			operator_suffixes = ("operator-otp-current-key-id", "operator-otp-current-key")
			seed_suffixes = ("operator-seed-login-id", "operator-seed-password", "operator-seed-totp-secret")
			enabled = "QELLO_AUTH_OPERATOR_SEED_ENABLED"
			retired = {
			    "QELLO_AUTH_OPERATOR_SEED_LOGIN_ID": "fixture-436-legacy",
			    "QELLO_AUTH_OPERATOR_SEED_PASSWORD": "FIXTURE_LEAK_436_PW_a9!",
			    "QELLO_AUTH_OPERATOR_SEED_TOTP_SECRET": base64.b32encode(bytes(range(20))).decode(),
			    "QELLO_AUTH_OPERATOR_SEED_NICKNAME": "fixture-436-nickname",
			    "QELLO_AUTH_OPERATOR_SEED_COARSE_REGION_CODE": "KR",
			    "QELLO_AUTH_OPERATOR_SEED_LOCALE": "ko-KR",
			    "QELLO_AUTH_OPERATOR_SEED_TIMEZONE": "Asia/Seoul"}
			seed_markers = tuple(retired.values())[:4]
			override = os.environ.get("QELLO_TEST_COMPOSE")
			docker = shutil.which("docker")
			if not override and docker is None:
			    raise RuntimeError("Compose unavailable: set QELLO_TEST_COMPOSE or install PATH docker compose")
			compose_command = [override] if override else [
			    docker, "--config", str(Path.home() / ".docker"), "compose"]
			try:
			    subprocess.run([*compose_command, "version", "--short"], capture_output=True,
			                   text=True, timeout=10, check=True)
			except (FileNotFoundError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
			    raise RuntimeError("Compose unavailable: QELLO_TEST_COMPOSE or PATH docker compose must run") from None
			workflow = yaml.safe_load((repository / ".github/workflows/deploy-test-server.yml").read_text())
			step = next(step for step in workflow["jobs"]["deploy"]["steps"]
			            if "SSM_PARAMETER_PATH_PREFIX" in step.get("env", {}))
			workflow_shell = step["run"]
			sentinel = "FIXTURE_LEAK_364_DO_NOT_PRINT"
			registry = "000000000000.dkr.ecr.fixture-region.amazonaws.com"
			repository_url = registry + "/app"
			image_a = repository_url + ":" + "a" * 40
			image_b = repository_url + ":" + "b" * 40
			image_c = repository_url + ":" + "c" * 40
			image_d = repository_url + ":" + "d" * 40
			signing_key = "QELLO_AUTH_ACCESS_TOKEN_SECRET"
			signing_suffix = "auth-token-secret"
			signing_old = "FIXTURE_LEAK_429_AUTH_OLD_" + "가" * 8
			fcm_old_marker = "FIXTURE_LEAK_429_FCM_OLD"
			base_env = ("APP_IMAGE='" + image_a + "'\\nSPRING_PROFILES_ACTIVE=test\\n"
			            "QELLO_DB_NAME=qello\\nQELLO_DB_USERNAME=qello\\n"
			            "QELLO_DB_PASSWORD=fixture-db\\nQELLO_MEDIA_BUCKET=fixture-bucket\\n"
			            + signing_key + "=" + signing_old + "\\n"
			            "OTHER='first\\nQELLO_NOTIFICATION_PUSH_TOKEN_CURRENT_KEY_ID=inside-other\\nlast'\\n")

			# 이 프로세스의 권한/clock/rename만 대체하고 실제 배포·파일·Compose 코드는 유지한다.
			host_runner = '''
			import ast, json, os, sys, time
			from pathlib import Path
			root = Path(os.environ["QELLO_SANDBOX"])
			tree = ast.parse(sys.stdin.read())
			call = tree.body.pop()
			scope = {}
			exec(compile(tree, "<actual-host-definitions>", "exec"), scope)
			scope["ROOT"] = root
			scope["STATE"] = root / ".runtime"
			# 함수 정의 시 캡처된 기본 TLS 경로도 sandbox에 맞춘다.
			for function in ("compose", "effective"):
			    scope[function].__defaults__ = (root,)
			# 실제 호스트의 데이터 EBS(/data) 대신 sandbox 안의 같은 구조를 쓴다(#394 Caddy 저장소).
			scope["CADDY_DATA"] = root / "data" / "caddy"
			scope["CLEAN_ENV"].update({
			    "PATH": str(root / "bin") + os.pathsep + os.environ["PATH"],
			    "HOME": str(root), "QELLO_SANDBOX": str(root),
			    "QELLO_FIXTURE_COMPOSE_COMMAND": os.environ["QELLO_FIXTURE_COMPOSE_COMMAND"],
			    "AWS_CONFIG_FILE": "/dev/null", "AWS_SHARED_CREDENTIALS_FILE": "/dev/null",
			})
			os.geteuid = lambda: 0
			os.chown = lambda *args: None
			os.fchown = lambda *args: None
			# 실제로 기다리지 않고 요청된 대기 시간만 기록한다(TLS probe 5초 간격 확인용).
			def sleep(seconds):
			    with (root / "host-sleeps.jsonl").open("a") as stream:
			        stream.write(json.dumps(seconds) + chr(10))
			time.sleep = sleep
			real_replace = os.replace
			control = json.loads((root / "fixture.json").read_text())
			actual_run = scope["subprocess"].run
			def run(args, **kwargs):
			    result = actual_run(args, **kwargs)
			    alter = control.get("alter_timeout")
			    if ((alter and chr(92) + "password" in args
			         and kwargs.get("input", b"").startswith((control["db_fixture"][alter] + chr(10)).encode()))
			            or (control.get("db_app_timeout") and "up" in args and args[-1] == "app")):
			        raise scope["subprocess"].TimeoutExpired(args, kwargs.get("timeout"))
			    return result
			scope["subprocess"].run = run
			def root_owned(info):
			    if not control.get("wrong_owner"):
			        return True
			    target = (root / "Caddyfile").stat()
			    return (info.st_dev, info.st_ino) != (target.st_dev, target.st_ino)
			scope["root_owned"] = root_owned
			failures = list(control.get("rename_failures", []))
			def replace(source, destination):
			    source, destination = Path(source), Path(destination)
			    operation = (source.parent.name + "/" + destination.name
			                 if source.parent.name in ("next", "restore", "interrupted")
			                 else destination.name)
			    if operation in failures:
			        failures.remove(operation)
			        raise OSError("injected rename failure")
			    real_replace(source, destination)
			    if operation == control.get("crash_after_rename"):
			        os._exit(91)
			os.replace = replace
			real_unlink = Path.unlink
			def unlink(path, *args, **kwargs):
			    if path.parent == scope["STATE"] and path.name in ("previous.json", "pending.json"):
			        with (root / "effects.jsonl").open("a") as stream:
			            stream.write(json.dumps(["unlink", path.name]) + chr(10))
			        if path.name == control.get("unlink_failure"):
			            raise OSError("injected unlink failure")
			        real_unlink(path, *args, **kwargs)
			        if path.name == control.get("crash_after_unlink"):
			            os._exit(91)
			    else:
			        real_unlink(path, *args, **kwargs)
			Path.unlink = unlink
			real_fsync = os.fsync
			def fsync(fd):
			    for name, path in (("live", root), ("state", scope["STATE"])):
			        if path.exists() and os.path.samestat(os.fstat(fd), path.stat()):
			            committing = not (path / "pending.json").exists()
			            with (root / "effects.jsonl").open("a") as stream:
			                stream.write(json.dumps(["fsync", name, committing]) + chr(10))
			            if control.get("fsync_failure") == name and (name == "live" or committing):
			                raise OSError("injected directory fsync failure")
			    real_fsync(fd)
			os.fsync = fsync
			exec(compile(ast.Module(body=[call], type_ignores=[]), "<actual-host-entrypoint>", "exec"), scope)
			'''

			# 가상 시계는 workflow 코드에만 준다. subprocess의 timeout 대기 폴링은 실제 time.sleep을 써야
			# 자식 프로세스 회수가 늦어도 가상 시각이 밀리지 않는다(#399).
			workflow_runner = '''
			import json, os, subprocess, sys, time, types
			from pathlib import Path
			root = Path(os.environ["QELLO_SANDBOX"])
			control = json.loads((root / "fixture.json").read_text())
			now = 0
			queries = 0
			def trace(event):
			    with (root / "workflow-trace.jsonl").open("a") as stream:
			        stream.write(json.dumps(event) + chr(10))
			def sleep(seconds):
			    global now
			    assert seconds > 0
			    trace(["sleep", seconds])
			    now += seconds
			clock = types.ModuleType("time")
			clock.__dict__.update(vars(time))
			clock.monotonic = lambda: now
			clock.sleep = sleep
			sys.modules["time"] = clock
			actual_run = subprocess.run
			def run(args, **kwargs):
			    global queries
			    if "get-command-invocation" in args:
			        outcomes = control.get("query_outcomes", [])
			        outcome = outcomes[queries] if queries < len(outcomes) else control.get("query_default")
			        queries += 1
			        trace(["query", kwargs.get("timeout"), now, outcome])
			        if outcome == "timeout":
			            raise subprocess.TimeoutExpired(args, kwargs["timeout"])
			    return actual_run(args, **kwargs)
			subprocess.run = run
			exec(compile(sys.stdin.read(), "<actual-workflow>", "exec"), {"__name__": "__main__"})
			'''

			# Compose 해석은 실제 바이너리에 맡기고 네트워크와 daemon 효과만 격리한다.
			boundary = '''
			import hashlib, json, os, subprocess, sys
			from pathlib import Path
			root = Path(os.environ["QELLO_SANDBOX"])
			control = json.loads((root / "fixture.json").read_text())
			args = sys.argv[1:]
			tool = Path(sys.argv[0]).name
			with (root / "effects.jsonl").open("a") as stream:
			    stream.write(json.dumps([tool, *args]) + chr(10))
			def finish(value, status=0):
			    print(json.dumps(value))
			    sys.exit(status)
			if tool == "aws":
			    if "get-parameter" in args:
			        name = args[args.index("--name") + 1]
			        assert name.startswith("/fixture/")
			        assert args[args.index("--region") + 1] == "fixture-region"
			        assert "--with-decryption" in args
			        suffix = name.rsplit("/", 1)[1]
			        error = control.get("parameter_errors", {}).get(suffix)
			        if error or suffix not in control["parameters"]:
			            print((error or "ParameterNotFound") + ": " + control["sentinel"]
			                  + " ".join(control["secret_sentinels"]), file=sys.stderr)
			            sys.exit(17)
			        if control.get("aws_failure"):
			            print(control["sentinel"] + " ".join(control["secret_sentinels"]), file=sys.stderr)
			            sys.exit(17)
			        if control.get("malformed") or suffix in control.get("malformed_parameters", []):
			            print(control["sentinel"] + " ".join(control["secret_sentinels"]))
			            sys.exit(0)
			        if suffix in control.get("responses", {}):
			            finish(control["responses"][suffix])
			        finish({"Parameter": {"Value": control["parameters"][suffix]}})
			    if "get-login-password" in args:
			        print(control["sentinel"])
			        sys.exit(0)
			    if "send-command" in args:
			        assert args[args.index("--instance-ids") + 1] == "fixture-instance"
			        payload = args[args.index("--parameters") + 1]
			        (root / "payload.json").write_text(payload)
			        command = json.loads(payload)["commands"][0]
			        source = command.split("<<'PY_HOST'" + chr(10), 1)[1].rsplit("PY_HOST", 1)[0]
			        result = subprocess.run([sys.executable, str(root / "host.py")], input=source,
			                                capture_output=True, text=True, timeout=45)
			        (root / "remote-output").write_text(result.stdout + result.stderr)
			        (root / "invocation.json").write_text(json.dumps({
			            "Status": "Success" if result.returncode == 0 else "Failed",
			            "StandardOutputContent": result.stdout, "StandardErrorContent": result.stderr,
			        }))
			        finish({"Command": {"CommandId": "fixture-command"}})
			    if "get-command-invocation" in args:
			        assert args[args.index("--command-id") + 1] == "fixture-command"
			        assert args[args.index("--instance-id") + 1] == "fixture-instance"
			        trace = [json.loads(line) for line in
			                 (root / "workflow-trace.jsonl").read_text().splitlines()]
			        outcome = [event for event in trace if event[0] == "query"][-1][3]
			        if outcome == "error":
			            print("InvocationDoesNotExist: " + control["sentinel"], file=sys.stderr)
			            sys.exit(24)
			        invocation = json.loads((root / "invocation.json").read_text())
			        if outcome is not None:
			            invocation["Status"] = outcome
			        finish(invocation)
			    raise AssertionError("unexpected AWS operation")
			if tool == "docker":
			    if control.get("docker_failure") in args:
			        print(control["sentinel"], file=sys.stderr)
			        sys.exit(23)
			    if args[0] == "login":
			        assert sys.stdin.read().strip() == control["sentinel"]
			        sys.exit(0)
			    containers_path = root / "containers.json"
			    containers = json.loads(containers_path.read_text()) if containers_path.exists() else {}
			    if args[0] == "ps":
			        assert args == ["ps", "-aq", "--no-trunc", "--filter", "label=com.docker.compose.project=qello",
			                        "--filter", "label=com.docker.compose.service=caddy"]
			        print(containers.get("caddy", {}).get("id", ""))
			        sys.exit(0)
			    if args[0] in ("inspect", "exec"):
			        running = containers["caddy"]
			        cid = running["id"]
			        mount = root / "Caddyfile"
			        if args[0] == "inspect":
			            assert args[1] == "--format" and args[-1] == cid
			            command = ["run", "--config", "/etc/caddy/Caddyfile", "--adapter", "caddyfile"]
			            if control.get("resume"):
			                command.append("--resume")
			            domain = control.get("mounted_domain", running["domain"])
			            finish([cid, not control.get("stopped"), domain, str(mount), False,
			                    "caddy", command])
			        assert args[1] == cid and args[-1] == "/etc/caddy/Caddyfile"
			        if control.get("stale_mount"):
			            mount = root / "old-Caddyfile"
			        if args[2] == "stat":
			            assert args[3:-1] == ["-Lc", "%d:%i"]
			            if control.get("stale_mount"):
			                info = mount.stat()
			                print(str(info.st_dev) + ":" + str(info.st_ino))
			            elif (root / "drift-after-pull").exists():
			                print("0:0")
			            else:
			                print(running["identity"])
			        else:
			            assert args[2:-1] == ["cat"]
			            sys.stdout.buffer.write(mount.read_bytes() + (b"# drift" if control.get("changed_content") else b""))
			        sys.exit(0)
			    assert args[0] == "compose"
			    if "config" in args:
			        location = Path(args[args.index("--env-file") + 1]).parent
			        if (control.get("compose_failure") and location.name == "next"
			                or control.get("published_config_failure")
			                and location == root and (root / ".runtime/pending.json").exists()):
			            print(control["sentinel"] + " ".join(control["secret_sentinels"]), file=sys.stderr)
			            sys.exit(19)
			        result = subprocess.run([*json.loads(os.environ["QELLO_FIXTURE_COMPOSE_COMMAND"]), *args[1:]],
			                                capture_output=True, timeout=20)
			        if location.name == "next" and "--format" in args and control.get("db_config_drift"):
			            config = json.loads(result.stdout)
			            config["services"]["db"]["restart"] = "always"
			            finish(config)
			        if location.name == "next" and "--format" in args and control.get("observe_stage"):
			            app = json.loads(result.stdout.decode().replace("$$", "$"))["services"]["app"]
			            digests = [hashlib.sha256((location / name).read_bytes()).hexdigest()
			                       for name in (".env", "compose.push.yaml")]
			            (root / "staged.json").write_text(json.dumps([digests, sorted(app["environment"])]))
			        sys.stdout.buffer.write(result.stdout)
			        sys.stderr.buffer.write(result.stderr)
			        sys.exit(result.returncode)
			    # Caddy 컨테이너 수명만 모사한다. Compose처럼 서비스 정의(env_file 값 포함)가 바뀌거나
			    # 컨테이너가 없을 때만 새로 만들고, caddy_recreate로 재생성 여부를 강제할 수 있다.
			    if "pull" in args and control.get("drift_after_pull"):
			        (root / "drift-after-pull").touch()
			    if "exec" in args and "psql" in args:
			        assert args[args.index("exec"):args.index("exec")+3] == ["exec", "-T", "db"]
			        state = root / "db-role"
			        role = state.read_text()
			        values = control["db_fixture"]
			        assert all(value not in arg for value in values.values() for arg in args)
			        assert all(value not in entry for value in values.values() for entry in os.environ.values())
			        host = args[args.index("-h") + 1]
			        data = sys.stdin.read().splitlines()
			        mode = "tcp" if host == "db" else "alter" if data else "socket"
			        if mode == "socket":
			            assert "-w" in args and host.startswith("/")
			            print("1")
			            sys.exit(0)
			        label = next(key for key in values if data[0] == values[key])
			        with (root / "effects.jsonl").open("a") as stream:
			            stream.write(json.dumps(["db", mode, label]) + chr(10))
			        if mode == "alter":
			            assert data == [values[label]] * 2 and "-w" in args
			            assert "statement_timeout=" in " ".join(args) and "lock_timeout=" in " ".join(args)
			            failure = control.get("alter_failure")
			            if failure != [label, "before"]:
			                state.write_text(label)
			            if failure and failure[0] == label:
			                print(values[label], file=sys.stderr)
			                sys.exit(2)
			        elif control.get("db_probe_error") == [role, label]:
			            print("temporary DNS failure", file=sys.stderr)
			            sys.exit(2)
			        elif role != label and control.get("db_probe_accept") != [role, label]:
			            user = args[args.index("-U") + 1]
			            print(f'psql: error: connection to server at "db" failed: FATAL:  password authentication failed for user "{user}"',
			                  file=sys.stderr)
			            sys.exit(2)
			        print("1")
			        sys.exit(0)
			    if "ps" in args:
			        assert args[-4:] == ["ps", "-a", "-q", "caddy"], args
			        print(containers.get("caddy", {}).get("id", ""))
			        sys.exit(0)
			    if "restart" in args:
			        assert args[-2:] == ["restart", "caddy"] and "caddy" in containers, args
			        sys.exit(0)
			    if "up" in args and args[-1] == "caddy":
			        fingerprint = hashlib.sha256(b"".join(
			            (root / name).read_bytes() for name in ("tls.env", "compose.tls.yaml"))).hexdigest()
			        current = containers.get("caddy")
			        forced = control.get("caddy_recreate")
			        if current is None or forced is True or (forced is None and current["fingerprint"] != fingerprint):
			            containers["serial"] = containers.get("serial", 0) + 1
			            info = (root / "Caddyfile").stat()
			            containers["caddy"] = {
			                "id": format(containers["serial"], "064x"), "fingerprint": fingerprint,
			                "identity": str(info.st_dev) + ":" + str(info.st_ino),
			                "domain": (root / "tls.env").read_text().strip().split("=", 1)[1]}
			            containers_path.write_text(json.dumps(containers))
			        sys.exit(0)
			    if "up" in args and args[-1] == "app" and control.get("track_app"):
			        config = subprocess.run(
			            [*json.loads(os.environ["QELLO_FIXTURE_COMPOSE_COMMAND"]),
			             *args[1:args.index("up")], "config", "--format", "json"],
			            capture_output=True, timeout=20, check=True)
			        app = json.loads(config.stdout.decode().replace("$$", "$"))["services"]["app"]
			        (root / "app-fingerprint").write_text(
			            hashlib.sha256(json.dumps(app, sort_keys=True).encode()).hexdigest())
			        if control.get("db_app_start_failure") and (root / "db-role").read_text() == "new":
			            sys.exit(23)
			    assert "pull" in args or "up" in args, args
			    sys.exit(0)
			if tool == "curl":
			    if "--resolve" in args:
			        # TLS probe. 결과는 이번 배포 기준 순번(tls_probe_base 이후)으로 정한다.
			        probes = [event for event in (json.loads(line) for line in
			                  (root / "effects.jsonl").read_text().splitlines())
			                  if event[0] == "curl" and "--resolve" in event]
			        index = len(probes) - 1 - control.get("tls_probe_base", 0)
			        outcomes = control.get("tls_probe_outcomes", [])
			        outcome = outcomes[index] if index < len(outcomes) else control.get("tls_probe_default", "ok")
			        host = args[args.index("--resolve") + 1].split(":", 1)[0]
			        strict = "-w" in args
			        if strict:
			            assert args[-2:] == ["-w", chr(10) + "%{http_code}"]
			        if host == control.get("bad_certificate"):
			            outcome = "fail"
			        if outcome != "ok":
			            # 실제 curl처럼 오류에 호스트 이름을 담아, 런타임이 이 출력을 버리는지 확인한다.
			            print("curl: (60) certificate problem for " + host + " " + control["sentinel"], file=sys.stderr)
			            sys.exit(60)
			        print(json.dumps({"status": "DOWN" if host == control.get("unhealthy") else "UP"}))
			        if strict:
			            print("302" if host == control.get("redirect") else "200", end="")
			        sys.exit(0)
			    if (control.get("health_failure") or
			            control.get("db_new_health_failure") and (root / "db-role").read_text() == "new"):
			        print(control["sentinel"] + " ".join(control["secret_sentinels"]), file=sys.stderr)
			        sys.exit(22)
			    print('{"status":"UP"}')
			    sys.exit(0)
			raise AssertionError("unexpected external tool")
			'''

			class Sandbox:
			    def __init__(self, name, existing=True, domain=fixture_domain):
			        self.root = temporary / name
			        self.root.mkdir(mode=0o700)
			        self.bin = self.root / "bin"
			        self.bin.mkdir()
			        (self.root / "data").mkdir()
			        self.domain = domain
			        self.control = {"sentinel": sentinel}
			        self.secret_sentinels = []
			        self.secrets("initial")
			        for tool in ("aws", "docker", "curl"):
			            executable = self.bin / tool
			            executable.write_text("#!" + sys.executable + "\\n" + textwrap.dedent(boundary))
			            executable.chmod(0o700)
			        (self.root / "host.py").write_text(textwrap.dedent(host_runner))
			        interpreter = self.bin / "python3"
			        interpreter.write_text("#!" + sys.executable + "\\n" + textwrap.dedent(workflow_runner))
			        interpreter.chmod(0o700)
			        compose = template.split("<<'COMPOSEEOF'\\n", 1)[1].split("\\nCOMPOSEEOF", 1)[0]
			        compose = compose.replace("$${", "${").replace("${app_port}", "8080")
			        if existing:
			            # 기존 롤백 시험의 초기 호스트는 별도 override 없이도 같은 FCM 값을 쓰는 픽스처다.
			            # #429의 실제 Compose 전달 경로는 boot_source로 렌더한 베이스에서 별도로 시험한다.
			            fcm_key = keys[4]
			            compose = compose.replace("      " + signing_key + ":",
			                                      "      " + fcm_key + ": ${" + fcm_key + "}\\n      " + signing_key + ":")
			            fcm = json.dumps(json.loads(self.values[fcm_key]), ensure_ascii=False, separators=(",", ":"))
			            (self.root / ".env").write_text(base_env + fcm_key + "=" + namespace["dotenv"](fcm) + "\\n")
			        (self.root / "compose.yaml").write_text(compose)
			        self.env = {
			            "PATH": str(self.bin) + os.pathsep + os.environ["PATH"], "HOME": str(self.root),
			            "QELLO_SANDBOX": str(self.root),
			            "QELLO_FIXTURE_COMPOSE_COMMAND": json.dumps(compose_command),
			            "APP_IMAGE": "fixture.invalid/polluted:parent",
			            signing_key: "polluted-parent",
			            **{key: "polluted-parent" for key in keys},
			            coordinate_id: "FIXTURE_COORDINATE_PARENT_ID",
			            coordinate_key: base64.b64encode(bytes(range(192, 224))).decode(),
			            **{key: "polluted-parent" for key in (*operator_keys, *retired)},
			            enabled: "true",
			        }

			    def secrets(self, label, credential_id="initial"):
			        credential = {
			            "type": "service_account", "project_id": "fixture-project",
			            "private_key_id": credential_id,
			            "private_key": sentinel + "\\nPEM$\\\\'\\\"\\nEND\\n" + fcm_old_marker,
			            "client_email": "fixture@example.invalid", "token_uri": "https://example.invalid/token",
			        }
			        self.values = dict(zip(keys, [
			            "fixture-" + label, base64.b64encode(bytes(range(32))).decode(),
			            base64.b64encode(bytes(range(32, 64))).decode(), "fixture-project",
			            json.dumps(credential, indent=2),
			        ]))
			        self.control["parameters"] = dict(zip(suffixes, self.values.values()))
			        offset = 64 + sum(label.encode("utf-8")) % 128
			        self.values[coordinate_id] = "FIXTURE_COORDINATE_390_ID_" + label
			        self.values[coordinate_key] = base64.b64encode(bytes(range(offset, offset + 32))).decode()
			        self.control["parameters"]["coordinate-current-key-id"] = self.values[coordinate_id]
			        self.control["parameters"]["coordinate-current-key"] = self.values[coordinate_key]
			        self.secret_sentinels.extend([self.values[coordinate_id], self.values[coordinate_key]])
			        # OTP key는 push AES·HMAC·좌표 key(모두 오름차순 연속 바이트)와 다른 고정 합성 32바이트다.
			        self.values.update(zip(operator_keys, (
			            "FIXTURE_OPERATOR_OTP_400_ID_" + label,
			            base64.b64encode(hashlib.sha256(("otp-" + label).encode()).digest()).decode())))
			        self.control["parameters"].update(zip(operator_suffixes, (self.values[key] for key in operator_keys)))
			        self.secret_sentinels.append(self.values[operator_keys[1]])
			        self.control["secret_sentinels"] = self.secret_sentinels
			        self.values[signing_key] = signing_old
			        self.secret_sentinels.extend([signing_old, fcm_old_marker])
			        self.control["parameters"].update({
			            "db-password": "fixture-db", signing_suffix: signing_old,
			            "tls-domain": self.domain,
			        })
			        self.save()

			    def save(self):
			        (self.root / "fixture.json").write_text(json.dumps(self.control))

			    def settings(self, image=image_b, rollback=False):
			        return {"region": "fixture-region", "prefix": "/fixture", "image": image,
			                "rollback": rollback}

			    def deploy(self, image=image_b, rollback=False):
			        self.save()
			        source = runtime + "\\nsys.exit(deploy(" + repr(self.settings(image, rollback)) + "))\\n"
			        return self.host(source)

			    def host(self, source):
			        result = subprocess.run([sys.executable, str(self.root / "host.py")], input=source,
			                                capture_output=True, text=True, env=self.env, timeout=45)
			        self.safe_output(result)
			        return result

			    def workflow(self, image=image_b, inputs=None):
			        self.save()
			        env = {**self.env, "AWS_REGION": "fixture-region", "INSTANCE_ID": "fixture-instance",
			               "ECR_REPOSITORY_URL": repository_url, "IMAGE_SHA": image.rsplit(":", 1)[1],
			               "SSM_PARAMETER_PATH_PREFIX": "/fixture", "REQUESTED_IMAGE_SHA": "",
			               **(inputs or {})}
			        result = subprocess.run(["bash", "-c", workflow_shell], cwd=repository,
			                                capture_output=True, text=True, env=env, timeout=60)
			        self.safe_output(result)
			        self.safe_files()
			        return result

			    def pair(self):
			        return {name: (self.root / name).read_bytes().decode("utf-8")
			                if (self.root / name).exists() else None
			                for name in (".env", "compose.push.yaml")}

			    def backup(self):
			        return json.loads((self.root / ".runtime/previous.json").read_text())

			    def effective(self, tls=False):
			        env = {"PATH": os.environ["PATH"], "HOME": str(self.root)}
			        args = [*compose_command, "--project-directory", str(self.root),
			                "--env-file", str(self.root / ".env"), "-f", str(self.root / "compose.yaml")]
			        if (self.root / "compose.push.yaml").exists():
			            args += ["-f", str(self.root / "compose.push.yaml")]
			        if tls:
			            args += ["-f", str(self.root / "compose.tls.yaml")]
			        result = subprocess.run(args + ["config", "--format", "json"], capture_output=True,
			                                text=True, env=env, timeout=20, check=True)
			        return json.loads(result.stdout.replace("$$", "$"))

			    def events(self):
			        path = self.root / "effects.jsonl"
			        return [json.loads(line) for line in path.read_text().splitlines()] if path.exists() else []

			    def tls_files(self):
			        return {name: (self.root / name).read_bytes() if (self.root / name).exists() else None
			                for name in tls_names}

			    def probes(self):
			        return [event for event in self.events() if event[0] == "curl" and "--resolve" in event]

			    def docker_tail(self, verb):
			        return [event[event.index(verb):] for event in self.events()
			                if event[0] == "docker" and verb in event]

			    def caddy_id(self):
			        path = self.root / "containers.json"
			        return json.loads(path.read_text()).get("caddy", {}).get("id") if path.exists() else None

			    def sleeps(self):
			        path = self.root / "host-sleeps.jsonl"
			        return [json.loads(line) for line in path.read_text().splitlines()] if path.exists() else []

			    def plan_probes(self, outcomes=(), default="ok", recreate=None):
			        # 이번 배포의 TLS probe 결과와 Caddy 재생성 여부를 정하고, 대기 기록을 비운다.
			        self.control["tls_probe_base"] = len(self.probes())
			        self.control["tls_probe_outcomes"] = list(outcomes)
			        self.control["tls_probe_default"] = default
			        self.control["caddy_recreate"] = recreate
			        (self.root / "host-sleeps.jsonl").unlink(missing_ok=True)

			    def safe_domain(self, result, domain):
			        # 도메인 원문과 고유 label은 tls.env·tls.dual·tls.api, 모의 컨테이너, 가짜 SSM 저장소, 가짜 도구 호출 기록에만 허용한다.
			        label = domain.split(".", 1)[0]
			        for text in (result.stdout, result.stderr):
			            assert domain not in text and label not in text, "domain leaked in output"
			        allowed = {"tls.env", "tls.dual", "tls.api", "fixture.json", "effects.jsonl", "containers.json"}
			        for file in self.root.rglob("*"):
			            if file.is_file() and file.relative_to(self.root).as_posix() not in allowed:
			                assert label.encode() not in file.read_bytes(), "domain leaked in " + str(file)
			        for event in self.events():
			            if any(label in str(argument) for argument in event):
			                assert event[0] == "curl" and "--resolve" in event, event

			    def trace(self):
			        return [json.loads(line) for line in
			                (self.root / "workflow-trace.jsonl").read_text().splitlines()]

			    def safe_output(self, result):
			        assert all(value not in result.stdout + result.stderr
			                   for value in [sentinel, *self.secret_sentinels]), "secret leaked in output"

			    def safe_files(self):
			        allowed = {".env", "fixture.json", ".runtime/previous.json", ".runtime/pending.json"}
			        for file in self.root.rglob("*"):
			            if file.is_file() and file.relative_to(self.root).as_posix() not in allowed:
			                content = file.read_bytes()
			                assert all(value.encode() not in content
			                           for value in [sentinel, *self.secret_sentinels]), str(file)

			    def assert_push(self):
			        actual = self.effective()["services"]["app"]["environment"]
			        assert actual[signing_key] == self.values[signing_key], "signing key mismatch"
			        for key in keys[:4]:
			            assert actual[key] == self.values[key], key
			        assert json.loads(actual[keys[4]]) == json.loads(self.values[keys[4]])
			        overlay = yaml.safe_load((self.root / "compose.push.yaml").read_text())
			        for key in (coordinate_id, coordinate_key):
			            assert actual.get(key) == self.values[key], "coordinate effective value mismatch: " + key
			            assert self.pair()[".env"].count(key + "=") == 1, "duplicate coordinate assignment"
			            assert overlay["services"]["app"]["environment"][key] == "${" + key + ":?required}"
			        expected = {**{key: self.values[key] for key in operator_keys}, enabled: "false"}
			        for key, value in expected.items():
			            assert actual.get(key) == value, "operator effective value mismatch: " + key
			            assert self.pair()[".env"].count(key + "=") == 1, "duplicate operator assignment: " + key
			            assert overlay["services"]["app"]["environment"][key] == "${" + key + ":?required}"
			        assert_clean_pair(self.pair())
			        assert not retired.keys() & actual.keys()
			        assert set(overlay["services"]["app"]["environment"]) == {
			            *keys, coordinate_id, coordinate_key, *expected}, "unexpected override keys"

			def assert_clean_pair(pair):
			    for content in pair.values():
			        assert all(key not in content for key in retired), "retired seed input in file"
			        assert all(marker not in content for marker in seed_markers), "legacy seed value in file"

			def success(result):
			    assert result.returncode == 0, result.stdout + result.stderr

			def failure(result, stage):
			    assert result.returncode == 1, result.stdout + result.stderr
			    assert "[qello] runtime " + stage + " FAILED" in result.stderr, result.stderr

			def assert_delivery_reads(events):
			    reads = [event[event.index("--name") + 1] for event in events if "get-parameter" in event]
			    assert not any("/fixture/" + suffix in reads for suffix in seed_suffixes), "attempted seed lookup"
			    for suffix in operator_suffixes:
			        assert reads.count("/fixture/" + suffix) == 1, suffix
			    assert reads.count("/fixture/db-password") == 1

			def boot_source(sandbox, max_metadata=False):
			    variables = {
			        "aws_region": "fixture-region", "ecr_registry": registry,
			        "ecr_repository_name": "app", "app_image_tag": "b" * 40, "app_port": 8080,
			        "media_bucket_name": "fixture-bucket", "spring_profiles_active": "test",
			        "compose_version": "v2.29.7", "db_password_parameter_name": "/fixture/db-password",
			        "auth_token_secret_parameter_name": "/fixture/auth-token-secret",
			        "coordinate_current_key_id_parameter_name": "/fixture/coordinate-current-key-id",
			        "coordinate_current_key_parameter_name": "/fixture/coordinate-current-key",
			        "tls_domain_parameter_name": "/fixture/tls-domain",
			    }
			    for name, suffix in zip((
			            "push_token_current_key_id_parameter_name",
			            "push_token_current_encryption_key_parameter_name",
			            "push_token_fingerprint_key_parameter_name",
			            "push_fcm_project_id_parameter_name", "push_fcm_credential_json_parameter_name"), suffixes):
			        variables[name] = "/fixture/" + suffix
			    for name, suffix in zip((
			            "operator_otp_current_key_id_parameter_name", "operator_otp_current_key_parameter_name"), operator_suffixes):
			        variables[name] = "/fixture/" + suffix
			    if max_metadata:
			        alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
			        def metadata(label, length):
			            return "".join(alphabet[byte % len(alphabet)]
			                           for byte in hashlib.shake_256(label.encode()).digest(length))
			        variables.update(ecr_repository_name="a" + metadata("repo", 255),
			                         app_image_tag=metadata("tag", 128), media_bucket_name=metadata("bucket", 63))
			        prefix = "/" + metadata("project", 126) + "/" + metadata("name", 128) + "/"
			        for key, value in list(variables.items()):
			            if key.endswith("_parameter_name"):
			                variables[key] = value.replace("/fixture/", prefix, 1)
			    expression = ("base64gzip(templatefile(" + json.dumps(str(template_path)) +
			                  ", jsondecode(" + json.dumps(json.dumps(variables)) + ")))")
			    result = subprocess.run(["terraform", "console", "-no-color"], input=expression,
			                            cwd=sandbox.root, capture_output=True, text=True, timeout=20, check=True)
			    compressed = base64.b64decode(json.loads(result.stdout))
			    assert len(compressed) <= 16384, len(compressed)
			    rendered = gzip.decompress(compressed).decode()
			    compose = rendered.split("<<'COMPOSEEOF'\\n", 1)[1].split("\\nCOMPOSEEOF", 1)[0]
			    (sandbox.root / "compose.yaml").write_text(compose)
			    python = rendered.split("<<'PY_RUNTIME'\\n", 1)[1].split("\\nPY_RUNTIME", 1)[0]
			    definitions = python.split("# BEGIN QELLO RUNTIME\\n", 1)[1].split("# END QELLO RUNTIME\\n", 1)[0]
			    assert ast.dump(ast.parse(definitions)) == ast.dump(ast.parse(runtime))
			    return python, compressed

			def caddyfile_blocks(text):
			    # 중괄호 블록 경로별 지시어 목록. 지시어 추가·삭제·이동을 모두 드러낸다.
			    stack, entries = [], []
			    for line in (line.strip() for line in text.splitlines()):
			        if not line:
			            continue
			        if line == "}":
			            stack.pop()
			        elif line.endswith("{"):
			            stack.append(line[:-1].strip())
			        else:
			            entries.append((tuple(stack), line))
			    assert not stack, "unbalanced Caddyfile"
			    return entries

			expected_caddyfile = [
			    (("",), "admin off"), (("",), "key_type p256"), (("",), "auto_https disable_redirects"),
			    (("", "servers"), "protocols h1 h2"),
			    (("{$QELLO_TLS_DOMAIN}", "tls"), "protocols tls1.2 tls1.3"),
			    (("{$QELLO_TLS_DOMAIN}", "tls", "issuer acme"), "dir https://acme-v02.api.letsencrypt.org/directory"),
			    (("{$QELLO_TLS_DOMAIN}", "tls", "issuer acme"), "disable_http_challenge"),
			    (("{$QELLO_TLS_DOMAIN}",), "reverse_proxy app:8080"),
			]

			# Compose의 !override 태그(병합 대신 대체)를 잃지 않고 읽는다. 태그가 붙은 목록은 ComposeOverride로
			# 남아 단정이 대체 의도를 직접 확인한다(D-7 SEC-D7-02). 다른 노드에 붙은 태그는 거부한다.
			class ComposeOverride(list):
			    pass
			class ComposeLoader(yaml.SafeLoader):
			    pass
			def construct_override(loader, node):
			    if not isinstance(node, yaml.SequenceNode):
			        raise yaml.constructor.ConstructorError(None, None, "unexpected !override node", node.start_mark)
			    return ComposeOverride(loader.construct_sequence(node, deep=True))
			ComposeLoader.add_constructor("!override", construct_override)
			def compose_yaml(text):
			    return yaml.load(text, Loader=ComposeLoader)

			# 2단계(#424) app 게시 기대값: 호스트 루프백 8080 하나.
			LOOPBACK = [(8080, "8080", "tcp", "127.0.0.1")]
			def app_publish(config):
			    return [(port.get("target"), str(port.get("published")), port.get("protocol"), port.get("host_ip"))
			            for port in config["services"]["app"].get("ports", [])]

			def write_stage1_tls(host, domain=fixture_domain, loopback=False):
			    # 1단계 runtime(origin/main 29872678, user_data.sh.tftpl tls_files)이 호스트에 남긴 형식 그대로다.
			    # compose.tls.yaml에 app ports override가 없어 base의 전체 주소 8080 게시가 남는다.
			    # Caddyfile과 이미지·edge 상수는 그 뒤 바뀌지 않았다.
			    quote = json.dumps
			    compose_tls = "\\n".join((
			        "services:", "  app:", "    networks:", "      - default", "      - edge",
			        "  caddy:",
			        "    image: " + quote("public.ecr.aws/docker/library/caddy:2.11.9@sha256:"
			                              "4851e54a46b206517c574821bb5cc67f170d2156041e9fbc4c9193b45e84a75b"),
			        "    restart: unless-stopped", "    env_file:", "      - " + quote(str(host.root / "tls.env")),
			        "    ports:", '      - "443:443/tcp"', "    volumes:",
			        "      - " + quote(str(host.root / "Caddyfile") + ":/etc/caddy/Caddyfile:ro"),
			        "      - " + quote(str(host.root / "data/caddy") + ":/data"),
			        "    networks:", "      edge:", "        ipv4_address: 10.255.250.2",
			        "    logging:", "      driver: json-file", "      options:",
			        '        max-size: "10m"', '        max-file: "3"', "",
			        "networks:", "  edge:", "    driver: bridge", "    ipam:", "      config:",
			        "        - subnet: 10.255.250.0/29", "          ip_range: 10.255.250.4/30",
			    )) + "\\n"
			    if loopback:
			        compose_tls = compose_tls.replace("  app:\\n", '  app:\\n    ports: !override\\n      - "127.0.0.1:8080:8080/tcp"\\n')
			    files = {"tls.env": "QELLO_TLS_DOMAIN=" + domain + "\\n", "Caddyfile": namespace["CADDYFILE"],
			             "compose.tls.yaml": compose_tls}
			    for name, data in files.items():
			        (host.root / name).unlink(missing_ok=True)
			        (host.root / name).write_text(data)
			        (host.root / name).chmod(0o600)
			    # 가짜 docker가 Caddy를 1단계 파일로 만든 컨테이너로 보게 한다.
			    containers = json.loads((host.root / "containers.json").read_text())
			    info = (host.root / "Caddyfile").stat()
			    containers["caddy"].update(domain=domain, identity=str(info.st_dev) + ":" + str(info.st_ino))
			    containers["caddy"]["fingerprint"] = hashlib.sha256(
			        (files["tls.env"] + compose_tls).encode()).hexdigest()
			    (host.root / "containers.json").write_text(json.dumps(containers))
			    if not loopback:
			        assert "!override" not in compose_tls and "127.0.0.1" not in compose_tls
			        assert app_publish(host.effective(tls=True)) == [(8080, "8080", "tcp", None)], "not a stage-1 host"
			    return {name: data.encode() for name, data in files.items()}

			# D-13: 새 배포 코드나 dotenv 인코더를 거치지 않고 시드가 켜진 파일 쌍을 만든다.
			def legacy_host(name, selected=retired, previous=True, preserve=True, image=image_b):
			    host = Sandbox(name, existing=False)
			    host.control["track_app"] = True
			    host.secret_sentinels.extend(seed_markers)
			    values = {key: host.values[key] for key in (*keys, coordinate_id, coordinate_key, *operator_keys)}
			    values[keys[4]] = json.dumps(json.loads(values[keys[4]]), separators=(",", ":"))
			    values.update({enabled: "true", **{key: retired[key] for key in selected}})
			    env = base_env.replace(image_a, image) + "FIXTURE_UNMANAGED=preserved\\n"
			    env += "".join(key + "=" + json.dumps(value).replace("$", "$$") + "\\n"
			                   for key, value in values.items())
			    unmanaged = "      FIXTURE_UNMANAGED: ${FIXTURE_UNMANAGED:?required}\\n"
			    overlay = "services:\\n  app:\\n    environment:\\n" + "".join(
			        "      " + key + ": ${" + key + ":?required}\\n" for key in values)
			    if preserve:
			        base = host.root / "compose.yaml"
			        base.write_text(base.read_text().replace("      " + signing_key + ":", unmanaged + "      " + signing_key + ":"))
			    else:
			        overlay += unmanaged
			    for filename, content in ((".env", env), ("compose.push.yaml", overlay)):
			        (host.root / filename).write_text(content)
			        (host.root / filename).chmod(0o600)
			    if previous:
			        state = host.root / ".runtime"
			        state.mkdir(mode=0o700)
			        backup = {**host.pair(), ".env": env.replace("FIXTURE_UNMANAGED=preserved", "FIXTURE_UNMANAGED=older")}
			        (state / "previous.json").write_text(json.dumps(backup))
			        (state / "previous.json").chmod(0o600)
			    (host.root / "containers.json").write_text(json.dumps({"caddy": {"id": "legacy"}}))
			    (host.root / ".runtime").mkdir(mode=0o700, exist_ok=True)
			    (host.root / ".runtime/lock").touch(mode=0o600)
			    write_stage1_tls(host, loopback=True)
			    app = host.effective(tls=True)["services"]["app"]
			    actual = app["environment"]
			    assert actual["FIXTURE_UNMANAGED"] == "preserved" and actual[signing_key] == signing_old
			    assert actual.keys() & retired.keys() == set(selected)
			    assert all(actual[key] == value for key, value in values.items()), "invalid legacy generation"
			    (host.root / "app-fingerprint").write_text(hashlib.sha256(json.dumps(app, sort_keys=True).encode()).hexdigest())
			    host.save()
			    return host

			def tls_view(config, root):
			    # 위치별 절대 경로만 다른 두 호스트의 TLS 구성을 비교하려고 sandbox 경로를 지운다.
			    view = {"caddy": config["services"]["caddy"], "app_networks": config["services"]["app"]["networks"],
			            "edge": config["networks"]["edge"]}
			    return json.loads(json.dumps(view).replace(str(root), "<ROOT>"))

			def assert_tls_deployment(host, domain, db_before):
			    files = host.tls_files()
			    assert files["tls.env"] == ("QELLO_TLS_DOMAIN=" + domain + "\\n").encode()
			    for name in tls_names:
			        assert stat.S_IMODE((host.root / name).stat().st_mode) == 0o600, name
			    assert stat.S_IMODE((host.root / "data/caddy").stat().st_mode) == 0o700
			    assert namespace["CADDY_DATA"] == Path("/data/caddy")
			    caddyfile = files["Caddyfile"].decode()
			    assert caddyfile_blocks(caddyfile) == expected_caddyfile, caddyfile
			    assert domain not in caddyfile and domain.encode() not in files["compose.tls.yaml"]
			    overlay = compose_yaml(files["compose.tls.yaml"])
			    env_file = overlay["services"]["caddy"]["env_file"]
			    app_override = overlay["services"]["app"]["ports"]
			    assert type(app_override) is ComposeOverride and app_override == ["127.0.0.1:8080:8080/tcp"], app_override
			    assert env_file == [str(host.root / "tls.env")] and os.path.isabs(env_file[0])
			    config = host.effective(tls=True)
			    caddy, app = config["services"]["caddy"], config["services"]["app"]
			    edge = config["networks"]["edge"]
			    assert caddy["image"] == namespace["CADDY_IMAGE"]
			    assert re.fullmatch(r"public\\.ecr\\.aws/docker/library/caddy:[0-9]+\\.[0-9]+\\.[0-9]+@sha256:[0-9a-f]{64}",
			                        caddy["image"]), caddy["image"]
			    published = {(name, port.get("target"), str(port.get("published")), port.get("protocol"), port.get("host_ip"))
			                 for name, service in config["services"].items() for port in service.get("ports", [])}
			    # 2단계(#424): caddy는 443/tcp 하나만, app은 호스트 루프백 8080 하나만 게시한다. 80은 어디에도 없다.
			    assert published == {("caddy", 443, "443", "tcp", None), ("app", 8080, "8080", "tcp", "127.0.0.1")}, published
			    assert len(caddy["ports"]) == 1 and len(app["ports"]) == 1
			    assert caddy["environment"] == {"QELLO_TLS_DOMAIN": domain}
			    assert [(volume["type"], volume["source"], volume["target"], bool(volume.get("read_only")))
			            for volume in caddy["volumes"]] == [
			        ("bind", str(host.root / "Caddyfile"), "/etc/caddy/Caddyfile", True),
			        ("bind", str(host.root / "data/caddy"), "/data", False)]
			    assert caddy["restart"] == "unless-stopped"
			    assert caddy["logging"] == {"driver": "json-file", "options": {"max-size": "10m", "max-file": "3"}}
			    assert set(caddy["networks"]) == {"edge"}
			    assert caddy["networks"]["edge"]["ipv4_address"] == namespace["EDGE_CADDY"]
			    assert set(app["networks"]) == {"default", "edge"}
			    assert set(config["services"]["db"].get("networks", {"default": None})) == {"default"}
			    assert config["services"]["db"] == db_before
			    assert edge["driver"] == "bridge" and not edge.get("internal")
			    ipam = edge["ipam"]["config"]
			    assert ipam == [{"subnet": namespace["EDGE_SUBNET"], "ip_range": namespace["EDGE_POOL"]}], ipam
			    subnet = ipaddress.ip_network(ipam[0]["subnet"])
			    pool = ipaddress.ip_network(ipam[0]["ip_range"])
			    caddy_address = ipaddress.ip_address(caddy["networks"]["edge"]["ipv4_address"])
			    gateway = next(subnet.hosts())
			    assert pool.subnet_of(subnet) and caddy_address in subnet and caddy_address != gateway
			    assert caddy_address not in pool and gateway not in pool
			    assert sum(1 for _ in pool.hosts()) >= 1
			    return config
			""";

	@Test
	@DisplayName("GH436-INT001: 구 시드만 제거하고 기존 설정·DB·권한을 보존한 후보와 실행 앱이 일치한다")
	void existingHostDeployment() throws Exception {
		run(ROTATION + """
				legacy = legacy_host("seed-enabled", previous=False, image=image_a)
				before = legacy.effective(tls=True)
				legacy.control["observe_stage"] = True
				success(legacy.workflow())
				legacy.assert_push()
				assert_running_pair(legacy)
				current = legacy.effective(tls=True)
				app = current["services"]["app"]
				old = before["services"]["app"]["environment"]
				assert app["image"] == image_b and current["services"]["db"] == before["services"]["db"]
				assert app["environment"] == {**{k: v for k, v in old.items() if k not in retired}, enabled: "false"}
				digests, staged_keys = json.loads((legacy.root / "staged.json").read_text())
				assert digests == [hashlib.sha256(text.encode()).hexdigest() for text in legacy.pair().values()]
				assert staged_keys == sorted(app["environment"])
				assert not any(path.exists() for path in slots(legacy))
				assert not list((legacy.root / ".runtime").glob("stage-*"))
				for path in (legacy.root, legacy.root / ".runtime"):
				    assert stat.S_IMODE(path.stat().st_mode) == 0o700
				for name in (".env", "compose.push.yaml", ".runtime/lock"):
				    assert stat.S_IMODE((legacy.root / name).stat().st_mode) == 0o600
				""" + initialDeployment());
	}

	private String initialDeployment() {
		return """
				host = Sandbox("existing")
				before = host.effective()
				original = host.pair()
				success(host.deploy())
				host.assert_push()
				actual = host.effective()
				assert host.env[enabled] == "true"
				for key in (*operator_keys, enabled):
				    assert host.env[key] != actual["services"]["app"]["environment"][key], "parent value used: " + key
				    assert key not in before["services"]["app"]["environment"], key
				assert actual["services"]["db"] == before["services"]["db"]
				for key, value in before["services"]["app"]["environment"].items():
				    assert actual["services"]["app"]["environment"][key] == value
				assert host.backup() == original
				assert actual["services"]["app"]["image"] == image_b
				for path in (host.root, host.root / ".runtime"):
				    assert stat.S_IMODE(path.stat().st_mode) == 0o700
				for name in (".env", "compose.push.yaml", ".runtime/previous.json", ".runtime/lock"):
				    assert stat.S_IMODE((host.root / name).stat().st_mode) == 0o600
				effects = [event for event in host.events() if event[0] == "docker"
				           and ("pull" in event or "up" in event)]
				assert [event[event.index("pull"):] for event in effects if "pull" in event] == [["pull", "app", "caddy"]]
				assert [event[event.index("up"):] for event in effects if "up" in event] == [
				    ["up", "-d", "--no-deps", "--force-recreate", "app"], ["up", "-d", "--no-deps", "caddy"]]
				assert not any("down" in event or "volume" in event for event in host.events())
				assert sorted(event[event.index("--name") + 1] for event in host.events()
				              if "get-parameter" in event) == sorted([
				    "/fixture/push-token-current-key-id", "/fixture/push-token-current-encryption-key",
				    "/fixture/push-token-fingerprint-key", "/fixture/push-fcm-project-id",
				    "/fixture/push-fcm-credential-json", "/fixture/coordinate-current-key-id",
				    "/fixture/coordinate-current-key", "/fixture/operator-otp-current-key-id",
				    "/fixture/operator-otp-current-key",
				    "/fixture/tls-domain", "/fixture/auth-token-secret", "/fixture/db-password",
				])
				assert not list((host.root / ".runtime").glob("stage-*"))
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""";
	}

	@Test
	@DisplayName("GH436-INT002: 폐기 대상이 아닌 override 전용 설정이 사라지면 게시 전에 거부한다")
	void unmanagedOverrideLossStopsBeforePull() throws Exception {
		run(ROTATION + """
				host = legacy_host("override-only", preserve=False)
				before, backup, running = host.pair(), host.backup(), running_app(host)
				inodes = [(host.root / name).stat().st_ino for name in before]
				failure(host.deploy(image_c), "validate")
				assert not host.docker_tail("pull") and not host.docker_tail("up")
				assert host.pair() == before and host.backup() == backup and not slots(host)[1].exists()
				assert [(host.root / name).stat().st_ino for name in before] == inodes
				assert running_app(host) == running
				host.safe_files()
				control = legacy_host("base-preserved")
				success(control.deploy(image_c))
				assert control.effective()["services"]["app"]["environment"]["FIXTURE_UNMANAGED"] == "preserved"
				control.assert_push()
				assert_running_pair(control)
				""");
	}

	@Test
	@DisplayName("INT002: 조회·파싱·Compose·각 rename 실패와 좌표 키 값 형식 오류 및 동시 잠금이 기존 일치 세트를 보존한다")
	void prepublicationAndRenameFailures() throws Exception {
		run(prepublicationFailureCases() + """
				# 모든 케이스의 시작 상태는 같은 성공 배포 결과다. 배포를 한 번만 실행하고 결과 파일을
				# 권한째 새 sandbox로 복제해 케이스 수만큼 늘던 실행 시간을 줄인다(#399).
				baseline = Sandbox("failure-baseline")
				success(baseline.deploy())
				def established(name):
				    host = Sandbox(name)
				    for relative in (".env", "compose.push.yaml"):
				        shutil.copy2(baseline.root / relative, host.root / relative)
				    shutil.copytree(baseline.root / ".runtime", host.root / ".runtime")
				    assert host.pair() == baseline.pair() and host.backup() == baseline.backup()
				    return host
				for index, (controls, stage) in enumerate(cases):
				    host = established("failure-" + str(index))
				    before, backup = host.pair(), host.backup()
				    starts = len([event for event in host.events() if "up" in event])
				    host.secrets("changed")
				    host.control.update(controls)
				    failure(host.deploy(image_c), stage)
				    assert host.pair() == before, "active pair changed in failure case " + str(index)
				    assert host.backup() == backup, "backup changed in failure case " + str(index)
				    if stage in ("secrets", "validate", "pull", "publish"):
				        assert len([event for event in host.events() if "up" in event]) == starts
				    host.safe_files()
				host = Sandbox("locked")
				success(host.deploy())
				before = host.pair()
				backup = host.backup()
				with (host.root / ".runtime/lock").open("a") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    failure(host.deploy(image_c), "prepare")
				    assert host.pair() == before
				    assert host.backup() == backup
				""");
	}

	private String prepublicationFailureCases() {
		return """
				cases = [
				    ({"aws_failure": True}, "secrets"), ({"malformed": True}, "secrets"),
				    ({"compose_failure": True}, "validate"),
				    ({"docker_failure": "login"}, "pull"),
				    ({"docker_failure": "pull"}, "pull"),
				    ({"docker_failure": "up"}, "start"),
				    ({"rename_failures": ["pending.json"]}, "publish"),
				    ({"rename_failures": ["next/.env"]}, "publish"),
				    ({"rename_failures": ["next/compose.push.yaml"]}, "publish"),
				    ({"published_config_failure": True}, "publish"),
				    ({"rename_failures": ["previous.json"]}, "backup"),
				]
				for suffix, value in (
				        ("coordinate-current-key-id", "한" * 85 + "a"),
				        ("coordinate-current-key", "invalid-base64"),
				        ("coordinate-current-key", base64.b64encode(bytes(range(31))).decode()),
				        ("coordinate-current-key", base64.b64encode(bytes(range(64, 96))).decode()[:-2] + "B=")):
				    cases.append(({"responses": {suffix: {"Parameter": {"Value": value}}}}, "secrets"))
				""";
	}

	@Test
	@DisplayName("INT014: 운영자 OTP key ID·key의 조회 누락·빈 값·NUL·형식·key 재사용 오류는 게시 전에 실패하고 기존 세트를 보존한다")
	void operatorOtpFailuresPreservePublishedPair() throws Exception {
		run("""
				host = Sandbox("operator-failure")
				success(host.deploy())
				before, backup = host.pair(), host.backup()
				starts = len([event for event in host.events() if "up" in event])
				host.secrets("changed")
				valid = copy.deepcopy(host.values)
				cases = []
				for field in (0, 1):
				    cases.append({"parameter_errors": {operator_suffixes[field]: "ParameterNotFound"}})
				    for value in ("", "\\0"):
				        cases.append({"responses": {operator_suffixes[field]: {"Parameter": {"Value": value}}}})
				for field, value in (
				        (0, "한" * 85 + "a"), (1, "invalid-base64"), (1, base64.b64encode(bytes(range(31))).decode()),
				        (1, valid[keys[1]]), (1, valid[keys[2]]), (1, valid[coordinate_key])):
				    cases.append({"responses": {operator_suffixes[field]: {"Parameter": {"Value": value}}}})
				for index, controls in enumerate(cases):
				    for name in ("parameter_errors", "responses"):
				        host.control.pop(name, None)
				    host.control.update(controls)
				    failure(host.deploy(image_c), "secrets")
				    assert host.pair() == before, "active pair changed in operator case " + str(index)
				    assert host.backup() == backup, "backup changed in operator case " + str(index)
				    assert len([event for event in host.events() if "up" in event]) == starts
				    assert not (host.root / ".runtime/pending.json").exists()
				    host.safe_files()
				for name in ("parameter_errors", "responses"):
				    host.control.pop(name, None)
				success(host.deploy(image_c))
				host.assert_push()
				assert host.backup() == before
				assert host.effective()["services"]["app"]["image"] == image_c
				""");
	}

	// 한 메서드에 모든 실패 케이스를 두면 자식 프로세스 180초 한도를 넘을 수 있어(#394) 실행 시간이 비슷하도록 나눈다.
	@Test
	@DisplayName("INT002: 좌표 키 파라미터 조회 오류·파싱 오류·빈 응답이 기존 일치 세트를 보존한다")
	void coordinateKeyParameterLookupFailures() throws Exception {
		run("""
				cases = []
				for suffix in ("coordinate-current-key-id", "coordinate-current-key"):
				    for error in ("ParameterNotFound", "AccessDenied"):
				        cases.append(({"parameter_errors": {suffix: error}}, "secrets"))
				    cases.append(({"malformed_parameters": [suffix]}, "secrets"))
				    responses = [{}, {"Parameter": {}}] + [
				        {"Parameter": {"Value": value}} for value in ("", " \\t\\r\\n", "\\0", None, 42, [], {})]
				    for response in responses:
				        cases.append(({"responses": {suffix: response}}, "secrets"))
				for index, (controls, stage) in enumerate(cases):
				    host = Sandbox("coordinate-failure-" + str(index))
				    success(host.deploy())
				    before, backup = host.pair(), host.backup()
				    starts = len([event for event in host.events() if "up" in event])
				    host.secrets("changed")
				    host.control.update(controls)
				    failure(host.deploy(image_c), stage)
				    assert host.pair() == before, "active pair changed in coordinate failure case " + str(index)
				    assert host.backup() == backup, "backup changed in coordinate failure case " + str(index)
				    if stage in ("secrets", "validate", "pull", "publish"):
				        assert len([event for event in host.events() if "up" in event]) == starts
				    host.safe_files()
				""");
	}

	@Test
	@DisplayName("INT003: health 실패 뒤 이전 이미지와 파일을 SSM 재조회 없이 수동 복구한다")
	void healthFailureAndManualRollback() throws Exception {
		run("""
				host = Sandbox("health")
				success(host.deploy(image_a))
				host.assert_push()
				host.secrets("B")
				success(host.deploy(image_b))
				host.assert_push()
				before, backup = host.pair(), host.backup()
				host.control["health_failure"] = True
				failure(host.deploy(image_c), "health")
				assert host.pair() == before and host.backup() == backup
				assert (host.root / ".runtime/pending.json").exists()
				reads = len([event for event in host.events() if "get-parameter" in event])
				host.control["health_failure"] = False
				host.control["aws_failure"] = True
				success(host.deploy(image_b, rollback=True))
				assert host.pair() == before
				host.assert_push()
				assert host.backup() == backup
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				assert host.effective()["services"]["app"]["image"] == image_b
				assert not (host.root / ".runtime/pending.json").exists()
				""");
	}

	@Test
	@DisplayName("INT004: 성공 A·B와 실패 C·성공 D 및 재실행이 직전 성공 백업 한 세트만 유지한다")
	void previousSuccessfulPairLifecycle() throws Exception {
		run("""
				host = Sandbox("lifecycle")
				success(host.deploy(image_a))
				host.assert_push()
				pair_a = host.pair()
				operator_a = {key: host.values[key] for key in operator_keys}
				host.secrets("B")
				assert all(host.values[key] != value for key, value in operator_a.items())
				success(host.deploy(image_b))
				host.assert_push()
				pair_b = host.pair()
				assert host.backup() == pair_a
				host.secrets("C")
				host.control["health_failure"] = True
				failure(host.deploy(image_c), "health")
				assert host.pair() == pair_b and host.backup() == pair_a
				host.control["health_failure"] = False
				success(host.deploy(image_b, rollback=True))
				assert host.backup() == pair_a
				host.secrets("D")
				success(host.deploy(image_d))
				host.assert_push()
				assert host.backup() == pair_b
				pair_d = host.pair()
				success(host.deploy(image_d))
				host.assert_push()
				assert host.pair() == pair_d and host.backup() == pair_b
				assert sorted(path.name for path in (host.root / ".runtime").iterdir()) == ["lock", "previous.json"]
				assert (host.root / ".env").read_text().count(keys[0] + "=") == 2
				""");
	}

	@Test
	@DisplayName("GH436-INT003: 시드 파라미터 없이 부팅과 workflow가 같은 앱 구성으로 수렴하고 OTP 재발급을 반영한다")
	void bootAndWorkflowConverge() throws Exception {
		run("""
				boot = Sandbox("boot", existing=False)
				existing = legacy_host("workflow", previous=False)
				source, compressed = boot_source(boot)
				success(boot.host(source))
				success(existing.workflow())
				assert_delivery_reads(boot.events())
				assert_delivery_reads(existing.events())
				boot.assert_push()
				existing.assert_push()
				boot_environment = boot.effective()["services"]["app"]["environment"]
				host_environment = existing.effective()["services"]["app"]["environment"]
				assert host_environment == {**boot_environment, "FIXTURE_UNMANAGED": "preserved"}
				assert boot_environment[enabled] == "false"
				assert len(compressed) <= 16384
				assert boot.effective()["services"]["app"]["image"] == image_b
				rotated = {
				    operator_keys[0]: "FIXTURE_OPERATOR_OTP_428_REISSUED_ID",
				    operator_keys[1]: base64.b64encode(hashlib.sha256(b"fixture-otp-key-428-reissue").digest()).decode(),
				}
				for host, deploy in ((boot, lambda: boot.host(source)), (existing, existing.workflow)):
				    prior = host.effective(tls=True)
				    pair = host.pair()
				    assert all(prior["services"]["app"]["environment"][key] != value
				               for key, value in rotated.items())
				    host.values.update(rotated)
				    host.control["parameters"].update({suffix: rotated[key]
				                                       for key, suffix in zip(operator_keys, operator_suffixes)
				                                       if key in rotated})
				    host.secret_sentinels.extend(rotated.values())
				    host.save()
				    offset = len(host.events())
				    success(deploy())
				    assert_delivery_reads(host.events()[offset:])
				    host.assert_push()
				    current = host.effective(tls=True)
				    assert current["services"]["app"]["environment"] == {
				        **prior["services"]["app"]["environment"], **rotated}, "reissue changed other app inputs"
				    assert current["services"]["db"] == prior["services"]["db"]
				    assert app_publish(current) == LOOPBACK
				    assert host.backup() == pair
				    host.safe_files()
				""");
	}

	@Test
	@DisplayName("INT006: AWS·JSON·Compose 실패가 출력과 진단 파일 및 SSM payload에 값을 남기지 않는다")
	void diagnosticAndPayloadRedaction() throws Exception {
		run("""
				for index, controls in enumerate((
				        {"aws_failure": True}, {"malformed": True}, {"compose_failure": True},
				        {"parameter_errors": {"coordinate-current-key-id": "AccessDenied"}},
				        {"parameter_errors": {"coordinate-current-key": "AccessDenied"}},
				        {"malformed_parameters": ["coordinate-current-key-id"]},
				        {"malformed_parameters": ["coordinate-current-key"]},
				        {"parameter_errors": {"operator-otp-current-key": "AccessDenied"}},
				        {"parameter_errors": {"operator-otp-current-key-id": "AccessDenied"}},
				        {"malformed_parameters": ["operator-otp-current-key"]},
				        {"responses": {"operator-otp-current-key": {"Parameter": {"Value": "invalid"}}}},
				        {"published_config_failure": True})):
				    host = legacy_host("redaction-" + str(index))
				    before = host.pair()
				    host.control.update(controls)
				    result = host.workflow()
				    assert result.returncode == 1, result.stdout + result.stderr
				    assert host.pair() == before
				    remote = (host.root / "remote-output").read_text()
				    assert "FAILED" in remote and sentinel not in remote
				    assert all(value not in remote for value in host.secret_sentinels)
				    host.safe_files()
				    payload = json.loads((host.root / "payload.json").read_text())
				    assert len(payload["commands"]) == 1
				    assert sentinel not in json.dumps(payload)
				    assert all(value not in payload["commands"][0] for value in host.secret_sentinels)
				""");
	}

	@Test
	@DisplayName("INT007: 동일 SHA 롤백은 이전 성공 또는 pending을 우선하고 복구 실패 시 원본을 보존한다")
	void sameImageRollbackAndInterruptedRecovery() throws Exception {
		run(legacyRollbackScenario() + """
				host = Sandbox("same-sha")
				success(host.deploy(image_a))
				host.assert_push()
				pair_a = host.pair()
				environment_a = host.effective()["services"]["app"]["environment"]
				host.secrets("rotated")
				success(host.deploy(image_a))
				pair_b = host.pair()
				assert pair_a != pair_b and host.backup() == pair_a
				reads = len([event for event in host.events() if "get-parameter" in event])
				host.control["aws_failure"] = True
				success(host.deploy(image_a, rollback=True))
				assert host.pair() == pair_a and host.backup() == pair_b
				assert host.effective()["services"]["app"]["environment"] == environment_a
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				interrupted = Sandbox("interrupted")
				success(interrupted.deploy(image_a))
				pair_a = interrupted.pair()
				interrupted.secrets("rotated")
				success(interrupted.deploy(image_a))
				pair_b = interrupted.pair()
				environment_b = interrupted.effective()["services"]["app"]["environment"]
				interrupted.secrets("broken")
				interrupted.control["rename_failures"] = ["next/compose.push.yaml", "restore/.env"]
				result = interrupted.deploy(image_c)
				failure(result, "publish")
				assert "runtime recovery REQUIRED" in result.stderr
				pending = interrupted.root / ".runtime/pending.json"
				assert json.loads(pending.read_text()) == pair_b
				assert interrupted.backup() == pair_a
				interrupted.control["aws_failure"] = True
				interrupted.control["rename_failures"] = ["interrupted/.env"]
				failure(interrupted.deploy(image_a, rollback=True), "recovery")
				assert json.loads(pending.read_text()) == pair_b
				assert interrupted.backup() == pair_a
				interrupted.control["rename_failures"] = []
				reads = len([event for event in interrupted.events() if "get-parameter" in event])
				success(interrupted.deploy(image_a, rollback=True))
				assert interrupted.pair() == pair_b
				assert interrupted.effective()["services"]["app"]["environment"] == environment_b
				assert interrupted.backup() == pair_a
				assert len([event for event in interrupted.events() if "get-parameter" in event]) == reads
				assert not pending.exists()
				""");
	}

	private String legacyRollbackScenario() {
		return """
				legacy = Sandbox("legacy-rollback")
				original = legacy.pair()
				success(legacy.deploy(image_b))
				legacy.assert_push()
				reads = len([event for event in legacy.events() if "get-parameter" in event])
				legacy.control["aws_failure"] = True
				success(legacy.workflow(image_a, inputs={"REQUESTED_IMAGE_SHA": "a" * 40}))
				assert legacy.pair() == original
				assert not (legacy.root / "compose.push.yaml").exists()
				restored = legacy.effective()["services"]["app"]["environment"]
				assert not any(key in restored for key in (*operator_keys, enabled, *retired))
				assert len([event for event in legacy.events() if "get-parameter" in event]) == reads
				""";
	}

	@Test
	@DisplayName("INT009: 순수 입력 검증과 실제 Compose round-trip이 잘못된 입력과 부모 환경 오염을 구별한다")
	void validationAndComposeRoundTrip() throws Exception {
		run(pushRejectionCandidates() + "rejected = rejected[len(keys) * 4:]\n" + pushRejectionDeployments() + """
				host.control["parameters"][suffixes[1]] = "invalid-base64"
				failure(host.deploy(), "secrets")
				assert host.pair() == before
				host.secrets("round-trip", credential_id="round-trip")
				success(host.deploy())
				host.assert_push()
				actual = host.effective()["services"]["app"]
				assert actual["image"] == image_b
				assert json.loads(actual["environment"][keys[4]]) == credential | {"private_key_id": "round-trip"}
				for identifier, offset in (("a" * 255, 96), ("한" * 85, 128)):
				    before_update = host.pair()
				    before_environment = host.effective()["services"]["app"]["environment"]
				    host.values[coordinate_id] = identifier
				    host.values[coordinate_key] = base64.b64encode(bytes(range(offset, offset + 32))).decode()
				    host.control["parameters"]["coordinate-current-key-id"] = identifier
				    host.control["parameters"]["coordinate-current-key"] = host.values[coordinate_key]
				    host.secret_sentinels.extend([identifier, host.values[coordinate_key]])
				    success(host.deploy())
				    host.assert_push()
				    assert host.backup() == before_update
				    environment = host.effective()["services"]["app"]["environment"]
				    assert all(environment[key] == value for key, value in before_environment.items()
				               if key not in (coordinate_id, coordinate_key))
				updated, backup = host.pair(), host.backup()
				success(host.deploy())
				host.assert_push()
				assert host.pair() == updated and host.backup() == backup
				""");
	}

	@Test
	@DisplayName("INT009B: push 값 누락·빈 값·NUL 입력은 순수 검증과 실제 배포에서 모두 거부되고 게시하지 않는다")
	void missingPushValuesRejected() throws Exception {
		run(pushRejectionCandidates() + "rejected = rejected[:len(keys) * 4]\n" + pushRejectionDeployments());
	}

	// INT009 거부 후보를 두 테스트로 나눈다. 배포마다 조회하는 SSM 값이 늘어 한 테스트가 시간 제한을 넘지 않게 한다.
	private String pushRejectionDeployments() {
		return """
				for candidate in rejected:
				    try:
				        namespace["validate_push"](candidate)
				    except (ValueError, KeyError):
				        pass
				    else:
				        raise AssertionError("invalid push input accepted")
				    host.secrets("initial")
				    for key, suffix in zip(keys, suffixes):
				        if key in candidate:
				            host.control["parameters"][suffix] = candidate[key]
				        else:
				            del host.control["parameters"][suffix]
				    failure(host.deploy(), "secrets")
				    assert host.pair() == before, "invalid push input published a pair"
				    assert not (host.root / ".runtime/previous.json").exists()
				    assert not any("up" in event for event in host.events())
				    host.safe_files()
				""";
	}

	private String pushRejectionCandidates() {
		return """
				host = Sandbox("round-trip")
				before = host.pair()
				valid = copy.deepcopy(host.values)
				credential = json.loads(valid[keys[4]])
				rejected = []
				for key in keys:
				    missing = copy.deepcopy(valid)
				    del missing[key]
				    rejected.append(missing)
				    for empty in ("", "  ", "\\0"):
				        rejected.append({**valid, key: empty})
				for key in keys[1:3]:
				    for size in (0, 16, 31, 33, 64):
				        rejected.append({**valid, key: base64.b64encode(bytes(range(size))).decode()})
				for malformed in ("%%%", "A" * 42 + "B=", valid[keys[1]][:-2] + "B="):
				    rejected.append({**valid, keys[1]: malformed})
				rejected.append({**valid, keys[2]: valid[keys[1]]})
				for bad in ("not-json", "[]", json.dumps({**credential, "type": "user"}),
				            json.dumps({**credential, "project_id": "different"}),
				            json.dumps({**credential, "private_key": ""})):
				    rejected.append({**valid, keys[4]: bad})
				""";
	}

	@Test
	@DisplayName("GH436-INT003: 실제 gzip 부팅과 workflow가 시드 접근 거부 상태에서 조회 시도 없이 같은 런타임을 전달한다")
	void terraformGzipAndBothDeliveryPaths() throws Exception {
		run(ROTATION
				+ """
						boot = Sandbox("rendered-boot", existing=False)
						existing = Sandbox("delivered-host", existing=False)
						for host in (boot, existing):
						    host.control["parameter_errors"] = dict.fromkeys(seed_suffixes, "AccessDenied")
						    host.save()
						existing_source, _ = boot_source(existing)
						success(existing.host(existing_source))
						assert_delivery_reads(existing.events())
						old_config = existing.effective(tls=True)
						old_tls = existing.tls_files()
						event_offset = len(existing.events())
						for host in (boot, existing):
						    set_rotation(host)
						source, compressed = boot_source(boot)
						assert len(compressed) <= 16384
						assert sentinel.encode() not in gzip.decompress(compressed)
						success(boot.host(source))
						success(existing.workflow())
						assert_delivery_reads(boot.events())
						assert_delivery_reads(existing.events()[event_offset:])
						command = json.loads((existing.root / "payload.json").read_text())["commands"][0]
						delivered = command.split("<<'PY_HOST'\\n", 1)[1].rsplit("PY_HOST", 1)[0]
						tree = ast.parse(delivered)
						tree.body.pop()
						assert ast.dump(tree) == ast.dump(ast.parse(runtime))
						boot.assert_push()
						existing.assert_push()
						boot_effects = [event for event in boot.events() if event[0] == "docker" and "up" in event]
						assert [event[event.index("up"):] for event in boot_effects] == [
						    ["up", "-d", "--wait", "db"], ["up", "-d", "--no-deps", "--force-recreate", "app"],
						    ["up", "-d", "--no-deps", "caddy"]]
						assert boot.effective()["services"]["app"] == existing.effective()["services"]["app"]
						assert_rotation(existing, old_config, image_b)
						assert existing.tls_files() == old_tls
						boot_reads = parameter_reads(boot.events())
						assert set(boot_reads) == set(parameter_reads(existing.events()[event_offset:]))
						assert boot_reads.count("/fixture/auth-token-secret") == 1
						assert parameter_reads(existing.events()[event_offset:]).count("/fixture/auth-token-secret") == 1
						assert not any(event == ["up", "-d", "--wait", "db"] for event in existing.docker_tail("up")[3:])
						for host in (boot, existing):
						    for name in (".env", "compose.push.yaml", ".runtime/lock"):
						        assert stat.S_IMODE((host.root / name).stat().st_mode) == 0o600
						""");
	}

	private static final String ROTATION = """
			signing_new = "FIXTURE_LEAK_429_AUTH_NEW_" + "나" * 8
			fcm_new_marker = "FIXTURE_LEAK_429_FCM_NEW"
			rotation_keys = (signing_key, keys[4])
			app_start = ["up", "-d", "--no-deps", "--force-recreate", "app"]
			def parameter_reads(events):
			    return [event[event.index("--name") + 1] for event in events if "get-parameter" in event]

			def set_rotation(host, sign=True, fcm=True):
			    if sign:
			        host.values[signing_key] = signing_new
			        host.control["parameters"][signing_suffix] = signing_new
			    if fcm:
			        credential = json.loads(host.values[keys[4]])
			        credential.update(private_key_id="fixture-429-new",
			                          private_key=credential["private_key"].replace(fcm_old_marker, fcm_new_marker))
			        host.values[keys[4]] = json.dumps(credential, indent=2)
			        host.control["parameters"][suffixes[4]] = host.values[keys[4]]
			    host.secret_sentinels.extend([signing_new, fcm_new_marker])
			    host.save()

			def slots(host):
			    return tuple(host.root / ".runtime" / name for name in ("previous.json", "pending.json"))

			def prepared_rotation(name):
			    host = Sandbox(name, existing=False)
			    host.control["track_app"] = True
			    source, _ = boot_source(host)
			    success(host.host(source))
			    # 같은 SHA를 쓰되 OTP 등 비-A 값만 바꿔 pending 우선 검증에 필요한 다른 previous를 만든다.
			    host.secrets("established")
			    success(host.deploy(image_b))
			    assert host.backup() != host.pair(), "setup did not create independent previous"
			    return host

			def rotation_hosts(name):
			    yield prepared_rotation(name), False
			    yield legacy_host("seed-" + name), True

			def assert_rotation(host, original, image):
			    observed = host.effective(tls=True)
			    app = observed["services"]["app"]
			    old_app = original["services"]["app"]["environment"]
			    expected_fcm = json.dumps(json.loads(host.values[keys[4]]), ensure_ascii=False, separators=(",", ":"))
			    expected = {**old_app, signing_key: host.values[signing_key], keys[4]: expected_fcm}
			    if old_app.get(enabled) == "true":
			        assert expected_fcm == old_app[keys[4]] and expected[signing_key] == old_app[signing_key]
			        expected = {**{k: v for k, v in old_app.items() if k not in retired}, enabled: "false"}
			        assert_clean_pair(host.pair())
			    assert app["image"] == image and app["environment"] == expected, "wrong effective app or image"
			    assert observed["services"]["db"] == original["services"]["db"], "DB configuration changed"

			def running_app(host):
			    return (host.root / "app-fingerprint").read_text()

			def assert_running_pair(host):
			    app = host.effective(tls=True)["services"]["app"]
			    expected = hashlib.sha256(json.dumps(app, sort_keys=True).encode()).hexdigest()
			    assert running_app(host) == expected, "running app does not match published pair"

			def recover_rotation(host, original, config):
			    previous, pending = slots(host)
			    assert json.loads(pending.read_text()) == original, "wrong pending pair"
			    backup = previous.read_bytes() if previous.exists() else None
			    offset, starts = len(host.events()), len(host.docker_tail("up"))
			    host.control["aws_failure"] = True
			    success(host.deploy(image_b, rollback=True))
			    assert not parameter_reads(host.events()[offset:]), "recovery queried SSM"
			    assert host.pair() == original and host.effective(tls=True) == config, "wrong recovered pair"
			    assert host.docker_tail("up")[starts:] == [app_start, ["up", "-d", "--no-deps", "caddy"]]
			    assert_running_pair(host)
			    assert not pending.exists()
			    assert (previous.read_bytes() if previous.exists() else None) == backup
			    host.safe_files()
			""";

	@Test
	@DisplayName("GH436-INT004: 폐기 키 하나 또는 서명·FCM 변경만으로도 health 후 previous와 pending을 순서대로 지운다")
	void rotationClearsBothSlotsAfterHealth() throws Exception {
		run(ROTATION + """
				for index, key in enumerate(retired):
				    host = legacy_host("single-" + key, selected=(key,), previous=index != 0)
				    before = host.effective(tls=True)
				    assert slots(host)[0].exists() == (index != 0) and not slots(host)[1].exists()
				    success(host.deploy(image_b))
				    assert_rotation(host, before, image_b)
				    assert_running_pair(host)
				    assert not any(path.exists() for path in slots(host)), key
				    ordered = [event[1] if event[0] == "unlink" else "health" for event in host.events()
				               if event[0] == "unlink" or (event[0] == "curl" and "--resolve" not in event)]
				    assert ordered == ["health", "previous.json", "pending.json"], key
				    host.safe_files()
				for sign, fcm in ((True, False), (False, True), (True, True), (False, False)):
				    host = prepared_rotation("rotation-" + str(sign) + "-" + str(fcm))
				    previous, pending = slots(host)
				    before, old_config = host.pair(), host.effective(tls=True)
				    offset = len(host.events())
				    set_rotation(host, sign, fcm)
				    success(host.deploy(image_c))
				    assert_rotation(host, old_config, image_c)
				    assert_running_pair(host)
				    assert not pending.exists()
				    events = host.events()[offset:]
				    ordered = [event[1] if event[0] == "unlink" else "health" for event in events
				               if event[0] == "unlink" or (event[0] == "curl" and "--resolve" not in event)]
				    if sign or fcm:
				        assert not previous.exists()
				        assert ordered == ["health", "previous.json", "pending.json"], ordered
				    else:
				        assert host.backup() == before
				        inode, pair = previous.stat().st_ino, host.pair()
				        success(host.deploy(image_c))
				        assert host.pair() == pair and host.backup() == before and previous.stat().st_ino == inode
				""");
	}

	@Test
	@DisplayName("GH436-INT006: 시드 종료·서명 회전 중 조회·검증·pull 실패는 게시나 실행 앱 재생성 전에 멈춘다")
	void rotationPrepublishFailuresKeepPublishedState() throws Exception {
		run(ROTATION + """
				def reject(host, seed, controls, stage):
				    before, backup, config = host.pair(), host.backup(), host.effective(tls=True)
				    starts, running = host.docker_tail("up"), running_app(host)
				    if not seed:
				        set_rotation(host)
				    host.control.update(controls)
				    failure(host.deploy(image_c), stage)
				    assert host.pair() == before and host.backup() == backup and not slots(host)[1].exists()
				    assert host.effective(tls=True) == config and running_app(host) == running
				    assert host.docker_tail("up") == starts
				    host.safe_files()
				for index, (controls, stage) in enumerate((
				        ({"parameter_errors": {signing_suffix: "AccessDenied"}}, "secrets"),
				        ({"responses": {signing_suffix: {"Parameter": {"Value": "too-short"}}}}, "secrets"),
				        ({"docker_failure": "pull"}, "pull"))):
				    for host, seed in rotation_hosts("prepublish-" + str(index)):
				        reject(host, seed, controls, stage)
				""");
	}

	@Test
	@DisplayName("GH436-INT006: 게시 중단과 start·health 실패는 공란 재시도를 막고 pending의 게시 전 앱을 복구한다")
	void rotationBeforeHealthRecoversPendingPair() throws Exception {
		run(ROTATION + """
				def interrupt(host, seed, controls, stage):
				    original, config = host.pair(), host.effective(tls=True)
				    before_app, backup = running_app(host), host.backup()
				    if not seed:
				        set_rotation(host)
				    host.control.update(controls)
				    result = host.deploy(image_c)
				    if stage == "interrupted":
				        assert result.returncode == 91 and host.pair() != original, "publish did not stop mid-rename"
				    else:
				        failure(result, stage)
				        assert host.pair() == original
				    assert (running_app(host) != before_app) == (stage == "health")
				    assert host.backup() == backup and "runtime complete OK" not in result.stdout
				    for key in controls:
				        del host.control[key]
				    offset, starts = len(host.events()), host.docker_tail("up")
				    assert json.loads(slots(host)[1].read_text()) == original != backup
				    failure(host.deploy(image_c), "recovery")
				    assert not parameter_reads(host.events()[offset:]) and host.docker_tail("up") == starts
				    assert host.backup() == backup
				    recover_rotation(host, original, config)
				for controls, stage in (
				        ({"crash_after_rename": "next/.env"}, "interrupted"),
				        ({"docker_failure": "up"}, "start"),
				        ({"health_failure": True}, "health")):
				    for host, seed in rotation_hosts("recovery-" + stage):
				        interrupt(host, seed, controls, stage)
				""");
	}

	@Test
	@DisplayName("GH436-INT007: 시드 종료·서명 회전 후 슬롯 삭제 실패나 중단은 새 앱과 복구용 pending을 남긴다")
	void rotationCleanupFailuresKeepPendingRecovery() throws Exception {
		run(ROTATION + """
				def interrupt_cleanup(host, seed, control, name):
				    previous, pending = slots(host)
				    original, config, backup = host.pair(), host.effective(tls=True), previous.read_bytes()
				    offset = len(host.events())
				    if not seed:
				        set_rotation(host)
				    host.control[control] = name
				    target = image_b if seed else image_c
				    result = host.deploy(target)
				    if control == "crash_after_unlink":
				        assert result.returncode == 91, "cleanup was not interrupted"
				    else:
				        failure(result, "rotation cleanup")
				    assert "runtime complete OK" not in result.stdout
				    events = host.events()[offset:]
				    ordered = [event[1] if event[0] == "unlink" else "health" for event in events
				               if event[0] == "unlink" or (event[0] == "curl" and "--resolve" not in event)]
				    expected = ["health", "previous.json"] + (["pending.json"] if name == "pending.json" else [])
				    assert ordered == expected, ordered
				    previous_kept = (control, name) == ("unlink_failure", "previous.json")
				    assert (previous.read_bytes() if previous.exists() else None) == (backup if previous_kept else None)
				    assert pending.is_file()
				    assert_rotation(host, config, target)
				    assert_running_pair(host)
				    del host.control[control]
				    recover_rotation(host, original, config)
				for control, name in (("unlink_failure", "previous.json"), ("crash_after_unlink", "previous.json"),
				                      ("unlink_failure", "pending.json")):
				    for host, seed in rotation_hosts(control + "-" + name):
				        interrupt_cleanup(host, seed, control, name)
				""");
	}

	@Test
	@DisplayName("GH436-INT005: 시드 종료·서명 회전 뒤 같은 SHA는 새 쌍만 쓰며 다음 이미지의 백업도 깨끗하다")
	void completedRotationOnlyAllowsNewPair() throws Exception {
		run(ROTATION + """
				for host, seed in rotation_hosts("forward"):
				    before = host.effective(tls=True)
				    if not seed:
				        set_rotation(host)
				    success(host.deploy(image_b))
				    rotated = host.pair()
				    assert_rotation(host, before, image_b)
				    assert not any(path.exists() for path in slots(host))
				    host.control["aws_failure"] = True
				    offset = len(host.events())
				    success(host.deploy(image_b, rollback=True))
				    assert host.pair() == rotated
				    assert_running_pair(host)
				    assert not any(path.exists() for path in slots(host))
				    starts = host.docker_tail("up")
				    failure(host.deploy(image_a, rollback=True), "secrets")
				    assert not parameter_reads(host.events()[offset:])
				    assert host.docker_tail("up") == starts and host.pair() == rotated
				    host.control["aws_failure"] = False
				    success(host.deploy(image_b))
				    assert host.pair() == rotated and not any(path.exists() for path in slots(host))
				    success(host.deploy(image_d))
				    assert_rotation(host, before, image_d)
				    assert_running_pair(host)
				    assert host.backup() == rotated
				    assert_clean_pair(host.backup())
				    if not seed:
				        assert all(marker not in slots(host)[0].read_text() for marker in (signing_old, fcm_old_marker))
				""");
	}

	@Test
	@DisplayName("GH436-INT008: TLS만 실패하면 시드 없는 새 앱을 유지하고, runtime 잠금 경합은 게시 전에 거절한다")
	void rotationTlsFailureAndLockContention() throws Exception {
		run(ROTATION + """
				for host, seed in rotation_hosts("rotation-tls"):
				    before = host.effective(tls=True)
				    if not seed:
				        set_rotation(host)
				    host.plan_probes(default="fail")
				    result = host.deploy(image_c)
				    failure(result, "tls")
				    assert "runtime complete OK" not in result.stdout and not any(path.exists() for path in slots(host))
				    assert_rotation(host, before, image_c)
				    assert_running_pair(host)
				    host.safe_files()
				    rotated = host.pair()
				    host.plan_probes()
				    success(host.deploy(image_c))
				    assert host.pair() == rotated and not any(path.exists() for path in slots(host))

				locked = prepared_rotation("rotation-lock")
				old_pair, old_backup, old_config = locked.pair(), locked.backup(), locked.effective(tls=True)
				events = locked.events()
				set_rotation(locked)
				with (locked.root / ".runtime/lock").open("a") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    failure(locked.deploy(image_c), "prepare")
				    assert locked.events() == events and locked.pair() == old_pair and locked.backup() == old_backup
				    assert not slots(locked)[1].exists()
				success(locked.deploy(image_c))
				assert_rotation(locked, old_config, image_c)
				assert_running_pair(locked)
				assert not any(path.exists() for path in slots(locked))
				""");
	}

	@Test
	@DisplayName("GH436-INT008: 정상·실패·비상 복구의 진단과 전달 payload에 구 시드와 서명·FCM 값이 남지 않는다")
	void rotationInputsDoNotLeakAcrossDeliveryAndRecovery() throws Exception {
		run(ROTATION
				+ """
						for host, seed in rotation_hosts("redacted-rotation"):
						    if not seed:
						        set_rotation(host)
						    _, compressed = boot_source(host)
						    markers = (signing_old, signing_new, fcm_old_marker, fcm_new_marker, *seed_markers)
						    assert all(marker.encode() not in gzip.decompress(compressed) for marker in markers), "boot leak"
						    original = host.pair()
						    host.control["health_failure"] = True
						    result = host.workflow(image_c)
						    assert result.returncode == 1 and "runtime health FAILED" in (host.root / "remote-output").read_text()
						    host.control["health_failure"] = False
						    saved_reads = parameter_reads(host.events())
						    success(host.workflow(image_b, inputs={"REQUESTED_IMAGE_SHA": "b" * 40}))
						    assert parameter_reads(host.events()) == saved_reads and host.pair() == original
						    assert_running_pair(host)
						    success(host.workflow(image_c))
						    assert not any(path.exists() for path in slots(host))
						    host.assert_push()
						    assert_running_pair(host)
						""");
	}

	@Test
	@DisplayName("INT010: 전체 배포 shell은 유효한 payload를 호스트에 전달하고 잘못된 prefix를 전송 전에 거부한다")
	void wholeShellDeliveryAndInvalidPrefix() throws Exception {
		run("""
				host = Sandbox("whole-shell")
				success(host.workflow())
				host.assert_push()
				assert host.effective()["services"]["app"]["image"] == image_b
				assert len([event for event in host.events() if "send-command" in event]) == 1
				payload = json.loads((host.root / "payload.json").read_text())
				assert len(payload["commands"]) == 1
				assert json.loads((host.root / "invocation.json").read_text())["Status"] == "Success"
				pair_b = host.pair()
				environment_b = host.effective()["services"]["app"]["environment"]
				host.secrets("workflow-C")
				assert all(environment_b[key] != host.values[key] for key in operator_keys)
				success(host.workflow(image_c))
				host.assert_push()
				pair_c = host.pair()
				assert pair_c != pair_b and host.backup() == pair_b
				reads = len([event for event in host.events() if "get-parameter" in event])
				host.control["aws_failure"] = True
				result = host.workflow(image_d, inputs={"REQUESTED_IMAGE_SHA": "d" * 40})
				assert result.returncode == 1, "unretained rollback image accepted"
				assert host.pair() == pair_c and host.backup() == pair_b
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				success(host.workflow(image_b, inputs={"REQUESTED_IMAGE_SHA": "b" * 40}))
				assert host.pair() == pair_b and host.backup() == pair_c
				assert host.effective()["services"]["app"]["environment"] == environment_b
				assert host.effective()["services"]["app"]["image"] == image_b
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				for index, prefix in enumerate(("", "fixture", "/fixture/", "/fixture//nested", "/fixture;bad")):
				    invalid = Sandbox("invalid-prefix-" + str(index))
				    before = invalid.pair()
				    result = invalid.workflow(inputs={"SSM_PARAMETER_PATH_PREFIX": prefix})
				    assert result.returncode == 1, result.stdout + result.stderr
				    assert not any("send-command" in event for event in invalid.events())
				    assert not (invalid.root / "payload.json").exists()
				    assert invalid.pair() == before
				""");
	}

	@Test
	@DisplayName("INT011: 조회 오류와 timeout 후 같은 명령을 백오프로 조회하여 한 번 전송으로 성공한다")
	void transientInvocationFailuresThenSuccess() throws Exception {
		run("""
				host = Sandbox("transient-invocation")
				outcomes = ["error", "timeout", "Pending", "Delayed", "InProgress", "Success"]
				host.control["query_outcomes"] = outcomes
				success(host.workflow(inputs={"QELLO_SSM_WAIT_TIMEOUT_SECONDS": "120",
				                              "QELLO_SSM_WAIT_INTERVAL_SECONDS": "5"}))
				host.assert_push()
				assert len([event for event in host.events() if "send-command" in event]) == 1
				queries = [event for event in host.trace() if event[0] == "query"]
				assert [event[3] for event in queries] == outcomes
				assert [event[1] for event in queries] == [30, 30, 30, 30, 30, 25]
				assert [event[2] for event in queries] == [0, 5, 15, 35, 65, 95]
				assert [event[1] for event in host.trace() if event[0] == "sleep"] == [5, 10, 20, 30, 30]
				assert len([event for event in host.events() if "get-command-invocation" in event]) == 5
				assert not any("wait" in event for event in host.events())
				""");
	}

	@Test
	@DisplayName("INT012: 종료 상태가 없는 조회는 가상 deadline에서 UNKNOWN으로 끝나고 명령을 재전송하지 않는다")
	void unknownInvocationHasBoundedDeadline() throws Exception {
		run("""
				for outcome in ("InProgress", "error", "timeout"):
				    host = Sandbox("unknown-" + outcome)
				    host.control["query_default"] = outcome
				    result = host.workflow(inputs={"QELLO_SSM_WAIT_TIMEOUT_SECONDS": "100",
				                                   "QELLO_SSM_WAIT_INTERVAL_SECONDS": "5"})
				    assert result.returncode == 1, result.stdout + result.stderr
				    assert result.stderr.strip() == "[qello] deployment status UNKNOWN", result.stderr
				    assert len([event for event in host.events() if "send-command" in event]) == 1
				    assert not any("wait" in event for event in host.events())
				    queries = [event for event in host.trace() if event[0] == "query"]
				    assert [event[2] for event in queries] == [0, 5, 15, 35, 65, 95]
				    assert [event[1] for event in queries] == [30, 30, 30, 30, 30, 5]
				    assert all(event[3] == outcome for event in queries)
				    assert [event[1] for event in host.trace() if event[0] == "sleep"] == [5, 10, 20, 30, 30, 5]
				    host.assert_push()
				""");
	}

	@Test
	@DisplayName("INT013: 잠금 획득 뒤 잔여 stage 디렉터리만 정리하고 복구 JSON과 같은 lock을 보존한다")
	void staleStagesPreserveRecoveryAndLock() throws Exception {
		run("""
				host = Sandbox("stale-stages")
				success(host.deploy())
				state = host.root / ".runtime"
				pending = state / "pending.json"
				pending.write_text(json.dumps(host.pair()))
				preserved = {path: path.read_bytes() for path in (pending, state / "previous.json")}
				lock_inode = (state / "lock").stat().st_ino
				for name in ("stage-abandoned", "stage-interrupted"):
				    nested = state / name / "next"
				    nested.mkdir(parents=True)
				    (nested / ".env").write_text(sentinel)
				(state / "stage-file").write_text("preserve non-directory")
				with (state / "lock").open("a") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    failure(host.deploy(), "prepare")
				    assert (state / "stage-abandoned/next/.env").exists()
				failure(host.deploy(), "recovery")
				assert not [path for path in state.glob("stage-*") if path.is_dir()]
				assert all(path.read_bytes() == content for path, content in preserved.items())
				assert (state / "stage-file").read_text() == "preserve non-directory"
				assert (state / "lock").stat().st_ino == lock_inode
				with (state / "lock").open("a") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				host.safe_files()
				""");
	}

	private static final String DUAL_TLS = """
			api_domain = "api." + fixture_domain
			single = namespace["CADDYFILE"]
			dual = single.replace("{$QELLO_TLS_DOMAIN} {", "{$QELLO_TLS_DOMAIN}, api.{$QELLO_TLS_DOMAIN} {")
			assert dual != single

			def prepared(name, parallel=False):
			    host = Sandbox(name)
			    success(host.deploy(image_a))
			    path = host.root / "Caddyfile"
			    assert path.read_text() == single
			    if parallel:
			        # 운영 전환은 범위 밖이다. 이미 병행 구성인 호스트를 합성한다.
			        path.write_text(dual)
			        marker = host.root / "tls.dual"
			        marker.write_text(api_domain + chr(10))
			        marker.chmod(0o600)
			    else:
			        assert not (host.root / "tls.dual").exists()
			    return host

			def snapshot(host):
			    names = (*tls_names, "tls.dual", "tls.api", ".env", "compose.push.yaml", "containers.json")
			    paths = [host.root / name for name in names]
			    return [(p.lstat().st_ino, p.lstat().st_mode, p.read_bytes()) for p in paths if p.exists()]

			def preflight(host, ready):
			    host.save()
			    before, start = snapshot(host), len(host.events())
			    result = host.host(runtime + chr(10) + "print(dual_preflight(), end='')")
			    if ready:
			        success(result)
			        assert result.stdout == dual
			    else:
			        assert result.returncode != 0 and not result.stdout
			    assert snapshot(host) == before
			    for event in host.events()[start:]:
			        assert event[0] == "docker" and any(x in event for x in ("ps", "inspect", "exec", "config"))

			def assert_proxy_untouched(host, start):
			    for event in host.events()[start:]:
			        if event[0] == "docker":
			            assert "restart" not in event and not ("up" in event and "caddy" in event)
			            assert "kill" not in event and "reload" not in event

			def assert_dual_probes(host, start):
			    assert host.probes()[start:] == [
			        ["curl", "-fsS", "--max-time", "5", "--resolve", domain + ":443:127.0.0.1",
			         "https://" + domain + "/actuator/health", "-w", chr(10) + "%{http_code}"]
			        for domain in (fixture_domain, api_domain)]
			""";

	private static final String MOUNT_GUARD = """
			def tls_identity(host):
			    result = {}
			    for name in (*tls_names, "tls.dual", "tls.api"):
			        path = host.root / name
			        if path.exists():
			            info = path.lstat()
			            result[name] = (info.st_dev, info.st_ino, info.st_mode, info.st_mtime_ns, path.read_bytes())
			    return result

			def diagnose(host, expected):
			    host.save()
			    def state():
			        paths = [p for p in (host.root / ".runtime").iterdir() if p.is_file()]
			        return snapshot(host), tls_identity(host), {p.name: (p.stat().st_ino, p.read_bytes()) for p in paths}
			    before, start = state(), len(host.events())
			    result = host.host(runtime + chr(10) + "print(mount_diagnosis())")
			    success(result)
			    assert result.stdout == expected + chr(10) and not result.stderr, result.stdout
			    assert state() == before
			    for event in host.events()[start:]:
			        assert event[0] == "docker" and event[1] in ("ps", "inspect", "exec")
			        if event[1] == "exec":
			            assert event[3] in ("cat", "stat")

			def refuse(host, after_pull=False, rollback=False):
			    before, start = snapshot(host), len(host.events())
			    result = host.deploy(image_a if rollback else image_b, rollback=rollback)
			    assert result.returncode == 1 and "FAILED" in result.stderr
			    assert snapshot(host) == before
			    events = host.events()[start:]
			    assert any("pull" in event for event in events) == after_pull
			    assert not any("up" in event or "restart" in event for event in events)
			    assert not (host.root / ".runtime/pending.json").exists()
			""";

	private static final String API_EDGE = DUAL_TLS + MOUNT_GUARD + """
			def api_host(name):
			    host = prepared(name)
			    assert not (host.root / "tls.api").exists()
			    (host.root / "Caddyfile").write_text(namespace["API_CADDYFILE"])
			    marker = host.root / "tls.api"
			    marker.write_text(api_domain + chr(10))
			    marker.chmod(0o600)
			    return host

			def assert_api_probe(host, start):
			    assert host.probes()[start:] == [
			        ["curl", "-fsS", "--max-time", "5", "--resolve", api_domain + ":443:127.0.0.1",
			         "https://" + api_domain + "/actuator/health", "-w", chr(10) + "%{http_code}"]]
			""";

	@Test
	@DisplayName("GH468-INT001: 배포와 롤백은 단일·병행·API 전용 구성을 보존하고 각 모드의 호스트만 검사한다")
	void apiEdgeDeployAndRollback() throws Exception {
		run(API_EDGE + """
				for mode in ("single", "dual", "api"):
				    host = api_host("edge-api") if mode == "api" else prepared("edge-" + mode, mode == "dual")
				    before, pair = tls_identity(host), host.pair()
				    if mode == "api":
				        diagnose(host, "API_OK")
				        host.control["bad_certificate"] = fixture_domain
				    for image, rollback in ((image_b, False), (image_a, True)):
				        start, probes = len(host.events()), len(host.probes())
				        host.control["aws_failure"] = rollback
				        success(host.deploy(image, rollback=rollback))
				        assert tls_identity(host) == before
				        assert host.effective(tls=True)["services"]["app"]["image"] == image
				        if rollback:
				            assert host.pair() == pair
				            assert not any("get-parameter" in event for event in host.events()[start:])
				        if mode == "single":
				            assert host.probes()[probes:] == [
				                ["curl", "-fsS", "--max-time", "5", "--resolve", fixture_domain + ":443:127.0.0.1",
				                 "https://" + fixture_domain + "/actuator/health"]]
				        else:
				            assert_proxy_untouched(host, start)
				            if mode == "dual":
				                assert_dual_probes(host, probes)
				            else:
				                assert_api_probe(host, probes)
				    host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH468-INT002: API 표지와 잠금 이상은 게시 전에 차단하고 검사 실패 시 프록시를 유지한다")
	void apiEdgeGuardFailures() throws Exception {
		run(API_EDGE + """
				host = api_host("edge-guards")
				marker = host.root / "tls.api"
				other = host.root / "tls.dual"
				original = marker.read_bytes()
				with (host.root / ".runtime/lock").open("rb") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    refuse(host)
				pending = host.root / ".runtime/api-tls.pending"
				pending.write_text("reserved")
				diagnose(host, "PENDING")
				refuse(host)
				assert pending.read_text() == "reserved"
				pending.unlink()
				shutil.copy2(marker, other)
				refuse(host)
				other.unlink()
				marker.write_text("api.other.example.test" + chr(10))
				refuse(host)
				marker.unlink()
				refuse(host)
				marker.write_bytes(original)
				marker.chmod(0o600)
				path = host.root / "Caddyfile"
				path.write_text(single)
				refuse(host)
				path.write_text(namespace["API_CADDYFILE"])
				host.control["parameters"]["tls-domain"] = "other.example.test"
				refuse(host)
				host.control["parameters"]["tls-domain"] = fixture_domain
				shutil.copy2(path, host.root / "old-Caddyfile")
				host.control["stale_mount"] = True
				refuse(host)
				del host.control["stale_mount"]
				before = tls_identity(host)
				for flag in ("bad_certificate", "redirect", "unhealthy"):
				    start, probes = len(host.events()), len(host.probes())
				    host.control[flag] = api_domain
				    result = host.deploy(image_b)
				    failure(result, "tls")
				    host.safe_domain(result, fixture_domain)
				    assert_api_probe(host, probes)
				    assert_proxy_untouched(host, start)
				    assert tls_identity(host) == before
				    del host.control[flag]
				""");
	}

	@Test
	@DisplayName("GH468-INT004: 직접 접속은 연결 주소를 사용하고 인증된 프록시의 단일 방문자 주소만 전달한다")
	void apiEdgeProxyTrustConfiguration() throws Exception {
		run("""
				config = namespace["API_CADDYFILE"]
				assert config.count("api.{$QELLO_TLS_DOMAIN} {") == 1 and "issuer acme" not in config
				assert "strict_sni_host on" in config and "auto_https off" in config
				assert "tls /data/api-tls/current/fullchain.pem /data/api-tls/current/privkey.pem" in config
				assert "mode verify_if_given" in config and "trust_pool file /data/api-tls/client-ca.pem" in config
				ranges = namespace["CF_RANGES"]
				networks = {ipaddress.ip_network(cidr) for cidr in ranges.split()}
				assert {network.version for network in networks} == {4, 6}
				assert all(network.is_global and network.prefixlen > 0 for network in networks)
				assert "@edge remote_ip " + ranges in config and "not remote_ip " + ranges in config
				cert = "{http.request.tls.client.certificate_der_base64} ^M[A-Za-z0-9+/=]+$"
				assert "vars_regexp outside " + cert in config
				assert "@missing not vars_regexp inside " + cert in config
				pattern = namespace["visitor_pattern"]()
				assert pattern in config
				for valid in ("192.0.2.10", "2001:db8::1", "2001:0db8:1:2:3:4:5:6"):
				    assert re.fullmatch(pattern, valid)
				for invalid in ("", "300.0.0.1", "192.0.2.1,192.0.2.2", "192.0.2.1:443", "1::2::3", "::1%lo"):
				    assert not re.fullmatch(pattern, invalid)
				assert 'header >Cache-Control "no-store"' in config
				lines = [line.strip() for line in config.splitlines()]
				expected = ["respond @unexpected 403", "vars visitor {remote_host}", "route @edge {",
				            "respond @missing 403", "respond @invalid 403", "vars visitor {http.request.header.CF-Connecting-IP}",
				            "reverse_proxy app:8080 {", "header_up X-Forwarded-For {http.vars.visitor}"]
				assert [line for line in lines if line in expected] == expected
				for header in ("CF-*", "X-Forwarded-*", "X-Real-IP", "True-Client-IP", "Forwarded"):
				    assert lines.index(expected[5]) < lines.index("request_header -" + header) < lines.index(expected[6])
				""");
	}

	@Test
	@DisplayName("GH462-INT001: 단일 구성 반복 배포와 롤백은 TLS 파일의 내용과 inode 및 권한을 유지한다")
	void mountGuardSingleDeployAndRollback() throws Exception {
		run(DUAL_TLS + MOUNT_GUARD + """
				host = prepared("mount-repeat")
				original, cid = tls_identity(host), host.caddy_id()
				assert set(original) == set(tls_names)
				assert all(stat.S_IMODE(value[2]) == 0o600 for value in original.values())
				for image, rollback in ((image_a, False), (image_b, False), (image_a, True)):
				    success(host.deploy(image, rollback=rollback))
				    assert tls_identity(host) == original and host.caddy_id() == cid
				    assert host.effective(tls=True)["services"]["app"]["image"] == image
				assert not host.docker_tail("restart")
				diagnose(host, "SINGLE_OK")
				""");
	}

	@Test
	@DisplayName("GH462-INT002: 파일 손상·권한·링크·마운트 불일치와 게시 직전 변경 시 앱 교체 전에 멈춘다")
	void mountGuardRejectsUnsafeState() throws Exception {
		run(DUAL_TLS + MOUNT_GUARD + """
				host = prepared("mount-reject")
				success(host.deploy(image_c))
				path = host.root / "Caddyfile"
				for flag in ("wrong_owner", "changed_content", "stopped"):
				    host.control[flag] = True
				    refuse(host)
				    del host.control[flag]
				path.chmod(0o644)
				refuse(host)
				path.chmod(0o600)
				path.write_text(single + "# drift")
				refuse(host)
				path.write_text(single)
				link = host.root / "hardlink"
				os.link(path, link)
				refuse(host)
				link.unlink()
				path.rename(link)
				path.symlink_to(link)
				refuse(host)
				path.unlink()
				link.rename(path)
				domain = host.root / "tls.env"
				original = domain.read_bytes()
				domain.write_text("QELLO_TLS_DOMAIN=other.example.test" + chr(10))
				refuse(host)
				domain.write_bytes(original)
				host.control["drift_after_pull"] = True
				refuse(host, after_pull=True)
				refuse(host, rollback=True)
				for name in tls_names:
				    (host.root / name).unlink()
				refuse(host)
				""");
	}

	@Test
	@DisplayName("GH462-INT003: 첫 설치 후 활성 마운트를 확인하고 기존 병행 설정을 재게시하지 않는다")
	void mountGuardFreshAndDual() throws Exception {
		run(DUAL_TLS + MOUNT_GUARD + """
				for host in (Sandbox("mount-first-failure"), prepared("mount-rename-failure")):
				    before, pair, cid = tls_identity(host), host.pair(), host.caddy_id()
				    if before:
				        host.control["parameters"]["tls-domain"] = "renamed.example.test"
				    host.control["docker_failure"] = "up"
				    failure(host.deploy(image_b), "start")
				    assert host.docker_tail("up")[-1][-1] == "app"
				    pending = host.root / ".runtime/pending.json"
				    assert pending.exists() and json.loads(pending.read_text()) == pair
				    assert tls_identity(host) == before and host.caddy_id() == cid
				    del host.control["docker_failure"]
				    host.control["aws_failure"] = True
				    success(host.deploy(image_a, rollback=True))
				    assert not pending.exists() and host.pair() == pair
				    assert host.effective(tls=bool(before))["services"]["app"]["image"] == image_a
				    assert tls_identity(host) == before and host.caddy_id() == cid
				fresh = Sandbox("mount-fresh")
				assert not tls_identity(fresh)
				success(fresh.deploy())
				assert_tls_deployment(fresh, fixture_domain, fresh.effective()["services"]["db"])
				diagnose(fresh, "SINGLE_OK")
				broken = Sandbox("mount-fresh-drift")
				broken.control["changed_content"] = True
				failure(broken.deploy(), "tls")
				assert not broken.docker_tail("restart")
				host = prepared("mount-dual", parallel=True)
				before, start = tls_identity(host), len(host.events())
				success(host.deploy(image_b))
				assert tls_identity(host) == before
				assert_proxy_untouched(host, start)
				diagnose(host, "DUAL_OK")
				""");
	}

	@Test
	@DisplayName("GH462-INT004: 읽기 전용 진단은 복구 전후와 잠금 경합·미완료 상태를 구분한다")
	void mountGuardReadOnlyDiagnosis() throws Exception {
		run(DUAL_TLS + MOUNT_GUARD + """
				host = prepared("mount-diagnosis")
				path = host.root / "Caddyfile"
				old = host.root / "old-Caddyfile"
				path.rename(old)
				shutil.copy2(old, path)
				diagnose(host, "MOUNT_MISMATCH")
				old.replace(path)
				diagnose(host, "SINGLE_OK")
				state = host.root / ".runtime"
				with (state / "lock").open("rb") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    diagnose(host, "BUSY")
				pending = state / "pending.json"
				pending.write_text("{}")
				diagnose(host, "PENDING")
				pending.unlink()
				path.chmod(0o644)
				diagnose(host, "INVALID")
				path.chmod(0o600)
				diagnose(host, "SINGLE_OK")
				write_stage1_tls(host)
				diagnose(host, "LEGACY")
				""");
	}

	@Test
	@DisplayName("GH458-INT001: 단일 설정을 유지하며 검증된 기본 이름에서만 두 호스트 후보를 생성한다")
	void dualTlsCandidateValidation() throws Exception {
		run(DUAL_TLS + """
				host = prepared("dual-candidate")
				preflight(host, True)
				derive = namespace["dual_domain"]
				limit = ("x" * 63 + ".") * 3 + "t" * 57
				assert len(derive(limit)) == 253 and derive(fixture_domain) == api_domain
				for invalid in (api_domain, limit + "t", "*.test", "a.test,b.test", "a.test" + chr(10), "127.0.0.1"):
				    try:
				        derive(invalid)
				    except ValueError:
				        continue
				    raise AssertionError("invalid base accepted")
				""");
	}

	@Test
	@DisplayName("GH458-INT002: 다른 파일·링크·컨테이너 불일치·잠금 경합에서는 사전 검사가 변경 없이 중단된다")
	void dualTlsPreflightGuards() throws Exception {
		run(DUAL_TLS + """
				host = prepared("dual-guards")
				path = host.root / "Caddyfile"
				old = host.root / "old-Caddyfile"
				shutil.copyfile(path, old)
				for flag in ("stale_mount", "changed_content", "stopped", "resume"):
				    host.control[flag] = True
				    preflight(host, False)
				    del host.control[flag]
				host.control["mounted_domain"] = "other.example.test"
				preflight(host, False)
				host.control["mounted_domain"] = fixture_domain
				with (host.root / ".runtime/lock").open("r") as lock:
				    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
				    start = len(host.events())
				    preflight(host, False)
				    assert len(host.events()) == start
				preflight(host, True)
				marker = host.root / "tls.dual"
				marker.write_text(api_domain + chr(10))
				marker.chmod(0o600)
				preflight(host, False)
				marker.unlink()
				path.unlink()
				path.symlink_to(old)
				preflight(host, False)
				""");
	}

	@Test
	@DisplayName("GH458-INT003: 배포와 SSM 없는 롤백이 병행 마운트를 유지하며 두 호스트를 모두 검증한다")
	void dualTlsDeployAndRollback() throws Exception {
		run(DUAL_TLS + """
				host = prepared("dual-preserve", parallel=True)
				pair, cid, files = host.pair(), host.caddy_id(), host.tls_files()
				inode = (host.root / "Caddyfile").stat().st_ino
				for image, rollback in ((image_b, False), (image_a, True)):
				    start, probes = len(host.events()), len(host.probes())
				    host.control["aws_failure"] = rollback
				    success(host.deploy(image, rollback=rollback))
				    assert host.tls_files() == files and host.caddy_id() == cid
				    assert (host.root / "Caddyfile").stat().st_ino == inode
				    assert (host.root / "tls.dual").read_text() == api_domain + chr(10)
				    assert host.effective(tls=True)["services"]["app"]["image"] == image
				    assert_proxy_untouched(host, start)
				    assert_dual_probes(host, probes)
				    if rollback:
				        assert not any("get-parameter" in event for event in host.events()[start:])
				        assert host.pair() == pair
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH458-INT004: 신규 인증서 실패·호스트 변경·설정 손상 시 병행 프록시 재시작과 단일 전환을 막는다")
	void dualTlsFailClosed() throws Exception {
		run(DUAL_TLS
				+ """
						host = prepared("dual-failure", parallel=True)
						start, files, cid = len(host.events()), host.tls_files(), host.caddy_id()
						for flag in ("bad_certificate", "unhealthy", "redirect"):
						    host.control[flag] = api_domain
						    probes = len(host.probes())
						    result = host.deploy(image_b)
						    failure(result, "tls")
						    host.safe_domain(result, fixture_domain)
						    assert host.tls_files() == files and host.caddy_id() == cid
						    assert_dual_probes(host, probes)
						    del host.control[flag]
						marker = host.root / "tls.dual"
						for fault in ("rename", "stale_mount", "corrupt", "single", "missing_marker"):
						    host.control["parameters"]["tls-domain"] = "other.example.test" if fault == "rename" else fixture_domain
						    host.control["stale_mount"] = fault == "stale_mount"
						    if fault == "stale_mount":
						        shutil.copyfile(host.root / "Caddyfile", host.root / "old-Caddyfile")
						    if fault == "corrupt":
						        (host.root / "Caddyfile").write_text(dual.replace("api.", "other."))
						    if fault == "single":
						        # 게시 경로만 단일 설정으로 교체돼도 병행 표지가 있으면 덮어쓰지 않는다.
						        replacement = host.root / "replacement"
						        replacement.write_text(single)
						        replacement.replace(host.root / "Caddyfile")
						    if fault == "missing_marker":
						        (host.root / "Caddyfile").write_text(dual)
						        marker.unlink()
						    before, events = snapshot(host), len(host.events())
						    result = host.deploy(image_c)
						    assert result.returncode == 1 and "FAILED" in result.stderr
						    assert snapshot(host) == before
						    assert not any("up" in event or "pull" in event for event in host.events()[events:])
						assert_proxy_untouched(host, start)
						host.safe_files()
						""");
	}

	@Test
	@DisplayName("GH394-INT001: 정상 배포가 TLS 파일·권한과 caddy edge·app default+edge·db 불변·443 단독 게시 구성을 만든다")
	void tlsNormalDeploymentArtifactsAndEffectiveConfig() throws Exception {
		run("""
				host = Sandbox("tls-normal")
				before = host.effective()
				success(host.deploy())
				assert_tls_deployment(host, fixture_domain, before["services"]["db"])
				assert host.effective(tls=True)["services"]["app"]["image"] == image_b
				assert host.docker_tail("pull") == [["pull", "app", "caddy"]]
				assert host.docker_tail("up") == [["up", "-d", "--no-deps", "--force-recreate", "app"],
				                                  ["up", "-d", "--no-deps", "caddy"]]
				assert host.docker_tail("restart") == []
				# 최초 설치의 후보 검증 단계에서는 staging의 tls.env를 읽는다.
				configs = [event for event in host.events() if event[0] == "docker" and "config" in event
				           and "compose.tls.yaml" in " ".join(event)]
				staged = [event for event in configs if event[event.index("--env-file") + 1].endswith("/next/.env")]
				assert staged, configs
				for event in staged:
				    overlay = [Path(event[index + 1]) for index, argument in enumerate(event)
				               if argument == "-f" and event[index + 1].endswith("compose.tls.yaml")]
				    assert len(overlay) == 1 and overlay[0].parent.name == "tls", event
				    assert overlay[0].parent.parent.name.startswith("stage-"), event
				assert host.probes() == [["curl", "-fsS", "--max-time", "5", "--resolve",
				                          fixture_domain + ":443:127.0.0.1",
				                          "https://" + fixture_domain + "/actuator/health"]]
				assert not any("-k" in event or "--insecure" in event for event in host.probes())
				assert [event[event.index("--name") + 1] for event in host.events()
				        if "get-parameter" in event].count("/fixture/tls-domain") == 1
				assert "tls-domain" not in (host.root / ".env").read_text()
				assert "QELLO_TLS_DOMAIN" not in (host.root / ".env").read_text()
				assert not (host.root / ".runtime/pending.json").exists()
				first_id, files = host.caddy_id(), host.tls_files()
				assert first_id is not None
				# 같은 입력의 재배포는 TLS 파일 바이트가 같고 Caddy를 강제 재생성·재기동하지 않는다.
				host.plan_probes()
				success(host.deploy())
				assert host.tls_files() == files and host.caddy_id() == first_id
				assert host.docker_tail("restart") == []
				assert not any("--force-recreate" in event for event in host.events()
				               if event[0] == "docker" and event[-1] == "caddy")
				# 도메인을 바꾸면 staging 검증이 새 tls.env를 읽어야 통과하고, 게시 뒤 새 값으로 수렴한다.
				renamed = "qello-394-renamed.example.test"
				host.control["parameters"]["tls-domain"] = renamed
				host.plan_probes()
				success(host.deploy(image_c))
				assert_tls_deployment(host, renamed, before["services"]["db"])
				assert host.caddy_id() != first_id and host.docker_tail("restart") == []
				assert host.probes()[-1][5] == renamed + ":443:127.0.0.1"
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH394-INT002: TLS 미적용 호스트에서 주입 문자열·IP·빈 값 도메인은 publish 전에 거부되고 TLS 파일을 만들지 않는다")
	void malformedDomainRejectedOnFreshHost() throws Exception {
		run(malformedDomainScenario() + """
				fresh = Sandbox("domain-fresh")
				reject_all(fresh)
				assert fresh.tls_files() == {name: None for name in tls_names}
				assert not (fresh.root / "data/caddy").exists()
				assert not (fresh.root / ".runtime/previous.json").exists()
				""");
	}

	@Test
	@DisplayName("GH394-INT002: TLS 적용 호스트에서 형식 오류 도메인과 SSM 응답 오류는 기존 TLS·app 파일을 바꾸지 않는다")
	void malformedDomainRejectedOnAppliedHost() throws Exception {
		run(malformedDomainScenario() + """
				applied = Sandbox("domain-applied")
				success(applied.deploy())
				reject_all(applied)
				# 형식 검사는 SSM 응답 타입 오류도 같은 단계에서 거부한다.
				for response in ({}, {"Parameter": {}}, {"Parameter": {"Value": None}}, {"Parameter": {"Value": 42}},
				                 {"Parameter": {"Value": ["inj394x.example.test"]}}):
				    before, files = applied.pair(), applied.tls_files()
				    applied.control["parameters"]["tls-domain"] = fixture_domain
				    applied.control["responses"] = {"tls-domain": response}
				    failure(applied.deploy(image_c), "secrets")
				    assert applied.pair() == before and applied.tls_files() == files
				""");
	}

	private String malformedDomainScenario() {
		return """
				rejected = [
				    "inj394a.example.test\\n:80 {", "inj394b.example.test {", "inj394c.example.test}",
				    "inj394d.example.test\\r", "inj394e.example.test\\nreverse_proxy evil:80",
				    "192.0.2.10", "198.51.100.7", "[2001:db8::1]", "2001:db8::1",
				    "", " ", "\\t", "*.inj394f.example.test", "Inj394g.example.test", "inj394h.example.test.",
				    "inj394i example.test", "$(inj394j).example.test", "${inj394k}.example.test", "inj394l'.example.test",
				    '"inj394m".example.test', "-inj394n.example.test", "inj394o-.example.test",
				    "inj394p..example.test", "inj394q", "a" * 64 + ".inj394r.example.test",
				    ".".join(["inj394s" + "b" * 56] * 4) + ".example.test", "inj394t.example.test\\0",
				    "inj394u.example.test/path", "inj394v.example.test:443", "inj394w.example.123",
				]
				assert len(".".join(["inj394s" + "b" * 56] * 4) + ".example.test") > 253
				def reject_all(host):
				    backup_path = host.root / ".runtime/previous.json"
				    for index, value in enumerate(rejected):
				        before, files = host.pair(), host.tls_files()
				        backup = backup_path.read_bytes() if backup_path.exists() else None
				        pulls, starts = len(host.docker_tail("pull")), len(host.docker_tail("up"))
				        logins = len([event for event in host.events() if "get-login-password" in event])
				        host.secrets("domain-" + str(index))
				        host.control["parameters"]["tls-domain"] = value
				        result = host.deploy(image_c)
				        failure(result, "secrets")
				        assert host.pair() == before, index
				        assert host.tls_files() == files, index
				        assert (backup_path.read_bytes() if backup_path.exists() else None) == backup, index
				        assert not (host.root / ".runtime/pending.json").exists()
				        assert len(host.docker_tail("pull")) == pulls and len(host.docker_tail("up")) == starts
				        assert len([event for event in host.events() if "get-login-password" in event]) == logins
				        assert not host.docker_tail("restart")
				        if len(value.strip()) >= 3:
				            assert value.strip() not in result.stdout + result.stderr, index
				        label = re.search(r"inj394[a-z]", value)
				        if label:
				            assert label[0] not in result.stdout + result.stderr, index
				            for file in host.root.rglob("*"):
				                if file.is_file() and file.name != "fixture.json":
				                    assert label[0].encode() not in file.read_bytes(), (index, str(file))
				        host.safe_files()
				""";
	}

	@Test
	@DisplayName("GH394-INT003: TLS probe 실패는 app 커밋 뒤 tls FAILED로 끝나고 pending 없이 다음 배포가 진행된다")
	void tlsFailureKeepsCommittedAppAndUnlocksNextDeploy() throws Exception {
		run("""
				host = Sandbox("tls-failure")
				original = host.pair()
				host.plan_probes(default="fail")
				result = host.deploy(image_b)
				failure(result, "tls")
				assert "runtime complete OK" not in result.stdout
				assert not (host.root / ".runtime/pending.json").exists()
				assert host.backup() == original
				committed = host.pair()
				host.assert_push()
				assert host.effective(tls=True)["services"]["app"]["image"] == image_b
				health = [event for event in host.events() if event[0] == "curl" and "--resolve" not in event]
				assert health and health[-1][-1] == "http://localhost:8080/actuator/health"
				assert len(host.probes()) == 36
				app_ports = host.effective(tls=True)["services"]["app"]["ports"]
				assert [(port["target"], str(port["published"]), port.get("host_ip")) for port in app_ports] == [
				    (8080, "8080", "127.0.0.1")]
				# 같은 실패 조건의 다음 일반 배포는 pending 거부(recovery) 없이 app을 다시 커밋한다.
				host.secrets("next")
				host.plan_probes(default="fail")
				result = host.deploy(image_c)
				failure(result, "tls")
				assert "runtime recovery FAILED" not in result.stderr
				assert host.effective()["services"]["app"]["image"] == image_c
				assert app_publish(host.effective(tls=True)) == LOOPBACK
				assert host.backup() == committed
				assert not (host.root / ".runtime/pending.json").exists()
				# 조건이 회복되면 일반 배포가 끝까지 성공한다.
				host.plan_probes()
				success(host.deploy(image_c))
				assert host.backup() == committed
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH394-INT004: Caddy는 재생성되지 않았고 첫 probe가 실패한 경우에만 한 번 재기동한다")
	void caddyRestartsOnceOnlyWhenNotRecreated() throws Exception {
		run("""
				host = Sandbox("tls-restart")
				success(host.deploy())
				def probe_window():
				    return len(host.probes()) - host.control["tls_probe_base"]
				def restart_order():
				    events = [event for event in host.events() if event[0] in ("docker", "curl")]
				    start = [index for index, event in enumerate(events) if event[0] == "curl" and "--resolve" in event]
				    return events, start[host.control["tls_probe_base"]:]
				# (a) 재생성 없음 + 첫 probe 실패 뒤 성공: 재기동 1회, probe 사이에 재기동.
				restarts = len(host.docker_tail("restart"))
				host.plan_probes(["fail", "ok"], recreate=False)
				before_id = host.caddy_id()
				success(host.deploy())
				assert host.caddy_id() == before_id
				assert len(host.docker_tail("restart")) - restarts == 1
				assert probe_window() == 2 and host.sleeps() == [5]
				events, probes = restart_order()
				between = events[probes[0] + 1:probes[1]]
				changes = []
				for event in between:
				    assert event[0] == "docker"
				    if event[1] == "exec":
				        assert event[3] in ("stat", "cat")
				    elif event[1] not in ("ps", "inspect"):
				        assert event[1] == "compose"
				        changes.append(event[-2:])
				assert changes == [["restart", "caddy"]], between
				# (b) 재생성됨 + 첫 probe 실패 뒤 성공: 재기동 0회.
				restarts = len(host.docker_tail("restart"))
				host.plan_probes(["fail", "ok"], recreate=True)
				success(host.deploy())
				assert host.caddy_id() != before_id
				assert len(host.docker_tail("restart")) == restarts
				assert probe_window() == 2 and host.sleeps() == [5]
				# (c) 재생성 없음 + 계속 실패: 재기동 1회 뒤 36회 probe, 5초 간격 35회 대기 후 실패.
				restarts = len(host.docker_tail("restart"))
				host.plan_probes(default="fail", recreate=False)
				failure(host.deploy(), "tls")
				assert len(host.docker_tail("restart")) - restarts == 1
				assert probe_window() == 36 and host.sleeps() == [5] * 35
				assert not (host.root / ".runtime/pending.json").exists()
				# 첫 probe 성공이면 재생성 여부와 무관하게 재기동하지 않는다.
				restarts = len(host.docker_tail("restart"))
				host.plan_probes(recreate=False)
				success(host.deploy())
				assert len(host.docker_tail("restart")) == restarts and probe_window() == 1 and host.sleeps() == []
				""");
	}

	@Test
	@DisplayName("GH394-INT005: rollback은 SSM을 조회하지 않고 tls.env·Caddyfile·Caddy·edge를 유지하며 app만 되돌린다")
	void rollbackKeepsTlsWithoutSsm() throws Exception {
		run("""
				host = Sandbox("tls-rollback")
				before_db = host.effective()["services"]["db"]
				success(host.deploy(image_a))
				pair_a = host.pair()
				host.secrets("B")
				success(host.deploy(image_b))
				assert host.backup() == pair_a
				files = host.tls_files()
				caddy_before = host.effective(tls=True)["services"]["caddy"]
				reads = len([event for event in host.events() if "get-parameter" in event])
				host.control["aws_failure"] = True
				host.control["parameters"]["tls-domain"] = "qello-394-other.example.test"
				host.plan_probes()
				result = host.deploy(image_a, rollback=True)
				success(result)
				assert "runtime tls SKIPPED" not in result.stdout
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				assert host.tls_files() == files
				assert host.pair() == pair_a
				config = assert_tls_deployment(host, fixture_domain, before_db)
				assert config["services"]["caddy"] == caddy_before
				assert config["services"]["app"]["image"] == image_a
				assert app_publish(config) == LOOPBACK
				assert host.docker_tail("up")[-2:] == [["up", "-d", "--no-deps", "--force-recreate", "app"],
				                                       ["up", "-d", "--no-deps", "caddy"]]
				assert host.probes()[-1][5] == fixture_domain + ":443:127.0.0.1"
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH394-INT006: tls-domain만 없거나 권한 오류면 pull·up·.env 쓰기 전에 실패하고 파일이 바이트 단위로 같다")
	void tlsDomainLookupFailureBeforePublish() throws Exception {
		run("""
				for index, error in enumerate(("ParameterNotFound", "AccessDenied")):
				    for applied in (False, True):
				        host = Sandbox("tls-lookup-" + str(index) + "-" + str(applied))
				        if applied:
				            success(host.deploy())
				        env_bytes = (host.root / ".env").read_bytes()
				        backup = host.root / ".runtime/previous.json"
				        backup_bytes = backup.read_bytes() if backup.exists() else None
				        files = host.tls_files()
				        counts = (len(host.docker_tail("pull")), len(host.docker_tail("up")),
				                  len([event for event in host.events() if "get-login-password" in event]))
				        host.secrets("changed")
				        host.control["parameter_errors"] = {"tls-domain": error}
				        failure(host.deploy(image_c), "secrets")
				        assert (host.root / ".env").read_bytes() == env_bytes
				        assert (backup.read_bytes() if backup.exists() else None) == backup_bytes
				        assert host.tls_files() == files
				        assert not (host.root / ".runtime/pending.json").exists()
				        assert counts == (len(host.docker_tail("pull")), len(host.docker_tail("up")),
				                          len([event for event in host.events() if "get-login-password" in event]))
				        assert not list((host.root / ".runtime").glob("stage-*"))
				        host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH394-INT007: 정상·TLS 실패·조회 실패 경로의 출력과 진단 파일에 합성 도메인 원문이 남지 않는다")
	void syntheticDomainNeverLeaks() throws Exception {
		run("""
				marker = "zq394leakmarker.dev-api.example.test"
				normal = Sandbox("leak-normal", domain=marker)
				result = normal.deploy()
				success(result)
				normal.safe_domain(result, marker)
				result = normal.workflow(image_c)
				success(result)
				normal.safe_domain(result, marker)
				assert marker not in (normal.root / "remote-output").read_text()
				assert marker not in (normal.root / "payload.json").read_text()
				tls_failure = Sandbox("leak-tls-failure", domain=marker)
				tls_failure.plan_probes(default="fail")
				result = tls_failure.deploy()
				failure(result, "tls")
				tls_failure.safe_domain(result, marker)
				tls_failure.plan_probes(default="fail")
				result = tls_failure.workflow(image_c)
				assert result.returncode == 1, result.stdout + result.stderr
				assert "runtime tls FAILED" in (tls_failure.root / "remote-output").read_text()
				tls_failure.safe_domain(result, marker)
				lookup = Sandbox("leak-lookup", domain=marker)
				success(lookup.deploy())
				lookup.control["parameter_errors"] = {"tls-domain": "AccessDenied"}
				result = lookup.deploy(image_c)
				failure(result, "secrets")
				lookup.safe_domain(result, marker)
				lookup.control["parameter_errors"] = {}
				lookup.control["parameters"]["tls-domain"] = marker + "\\n:80 {"
				result = lookup.workflow(image_c)
				assert result.returncode == 1, result.stdout + result.stderr
				lookup.safe_domain(result, marker)
				rollback = lookup.deploy(image_a, rollback=True)
				success(rollback)
				lookup.safe_domain(rollback, marker)
				""");
	}

	@Test
	@DisplayName("GH394-INT008: 부팅 map과 workflow 경로가 같은 TLS 구성으로 수렴하고 렌더 gzip이 16 KiB 이하다")
	void bootAndWorkflowConvergeOnTls() throws Exception {
		run("""
				boot = Sandbox("tls-boot", existing=False)
				existing = Sandbox("tls-workflow")
				source, compressed = boot_source(boot)
				assert len(compressed) <= 16384, len(compressed)
				settings = ast.literal_eval(ast.parse(source).body[-1].value.args[0].args[0])
				assert settings["tls_domain_parameter"] == "/fixture/tls-domain"
				assert "prefix" not in settings
				assert "/fixture/tls-domain" not in settings["parameters"].values()
				assert set(settings["parameters"]) == {*namespace["PARAMETER_KEYS"], "QELLO_DB_PASSWORD",
				                                       "QELLO_AUTH_ACCESS_TOKEN_SECRET"}
				success(boot.host(source))
				success(existing.workflow())
				boot_files, workflow_files = boot.tls_files(), existing.tls_files()
				assert boot_files["Caddyfile"] == workflow_files["Caddyfile"]
				assert boot_files["tls.env"] == workflow_files["tls.env"] == ("QELLO_TLS_DOMAIN=" + fixture_domain + "\\n").encode()
				assert (boot_files["compose.tls.yaml"].decode().replace(str(boot.root), "<ROOT>")
				        == workflow_files["compose.tls.yaml"].decode().replace(str(existing.root), "<ROOT>"))
				boot_config = assert_tls_deployment(boot, fixture_domain, boot.effective()["services"]["db"])
				workflow_config = assert_tls_deployment(existing, fixture_domain, existing.effective()["services"]["db"])
				assert tls_view(boot_config, boot.root) == tls_view(workflow_config, existing.root)
				assert app_publish(boot_config) == app_publish(workflow_config) == LOOPBACK
				assert "/fixture/tls-domain" in [event[event.index("--name") + 1] for event in boot.events()
				                                  if "get-parameter" in event]
				assert boot.docker_tail("pull") == [["pull", "app", "caddy"], ["pull", "db"]]
				assert existing.docker_tail("pull") == [["pull", "app", "caddy"]]
				assert len(boot.probes()) == len(existing.probes()) == 1
				""");
	}

	@Test
	@DisplayName("GH394-INT011: TLS 미적용 호스트의 rollback은 SSM 없이 app만 되돌리고 tls SKIPPED로 TLS 파일을 만들지 않는다")
	void rollbackOnHostWithoutTlsSkipsTls() throws Exception {
		run("""
				host = Sandbox("tls-less-rollback")
				success(host.deploy(image_a))
				pair_a = host.pair()
				host.secrets("B")
				success(host.deploy(image_b))
				assert host.backup() == pair_a
				# D-6 형태의 호스트: app 세트와 previous는 있고 TLS 파일·Caddy 저장소·컨테이너는 없다.
				for name in tls_names:
				    (host.root / name).unlink()
				shutil.rmtree(host.root / "data/caddy")
				(host.root / "containers.json").unlink()
				events_before = len(host.events())
				host.control["aws_failure"] = True
				host.plan_probes()
				result = host.deploy(image_a, rollback=True)
				success(result)
				assert "[qello] runtime tls SKIPPED" in result.stdout
				assert "[qello] runtime complete OK" in result.stdout
				new_events = host.events()[events_before:]
				assert not any("get-parameter" in event for event in new_events)
				assert not any(event[0] == "docker" and "caddy" in event for event in new_events)
				assert not any(event[0] == "curl" and "--resolve" in event for event in new_events)
				assert not any("compose.tls.yaml" in " ".join(event) for event in new_events)
				assert host.tls_files() == {name: None for name in tls_names}
				assert not (host.root / "data/caddy").exists()
				assert host.pair() == pair_a
				assert host.effective()["services"]["app"]["image"] == image_a
				# TLS override가 없는 호스트는 base compose 게시가 남는다. 2단계에서 바꾸지 않는다(H-9, SG에 8080 규칙 없음).
				assert app_publish(host.effective()) == [(8080, "8080", "tcp", None)]
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH424-INT001: 정상 배포는 app을 127.0.0.1:8080 하나로만 게시하고 health는 localhost:8080으로 확인하며 재배포에도 같다")
	void loopbackPublishOnNormalDeployment() throws Exception {
		run("""
				host = Sandbox("loopback-normal")
				before = host.effective()
				# base compose 단독은 여전히 전체 주소 게시다. 루프백은 TLS override의 대체로만 생긴다.
				assert app_publish(before) == [(8080, "8080", "tcp", None)]
				success(host.deploy())
				config = assert_tls_deployment(host, fixture_domain, before["services"]["db"])
				published = sorted((name, port.get("target"), str(port.get("published")), port.get("protocol"),
				                    port.get("host_ip"))
				                   for name, service in config["services"].items() for port in service.get("ports", []))
				assert published == [("app", 8080, "8080", "tcp", "127.0.0.1"), ("caddy", 443, "443", "tcp", None)]
				assert app_publish(config) == LOOPBACK
				assert not any(entry[2] in ("80", "2019") or entry[3] == "udp" for entry in published), published
				health = [event for event in host.events() if event[0] == "curl" and "--resolve" not in event]
				assert health and all(event[-1] == "http://localhost:8080/actuator/health" for event in health)
				assert not (host.root / ".runtime/pending.json").exists()
				files = host.tls_files()
				host.plan_probes()
				success(host.deploy())
				assert host.tls_files()["compose.tls.yaml"] == files["compose.tls.yaml"]
				assert app_publish(host.effective(tls=True)) == LOOPBACK
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH424-INT002: 1단계 형식 compose.tls.yaml이 남은 호스트의 일반 배포는 2단계 형식으로 바꾸고 app을 재생성해 루프백 하나로 게시한다")
	void stageOneHostUpgradesToLoopback() throws Exception {
		run("""
				host = Sandbox("stage1-upgrade")
				before = host.effective()
				success(host.deploy(image_a))
				stage1 = write_stage1_tls(host)
				ups = len(host.docker_tail("up"))
				host.secrets("B")
				host.plan_probes()
				success(host.deploy(image_b))
				config = assert_tls_deployment(host, fixture_domain, before["services"]["db"])
				assert config["services"]["app"]["image"] == image_b
				assert app_publish(config) == LOOPBACK
				files = host.tls_files()
				assert files["compose.tls.yaml"] != stage1["compose.tls.yaml"]
				assert files["tls.env"] == stage1["tls.env"] and files["Caddyfile"] == stage1["Caddyfile"]
				assert host.docker_tail("up")[ups:] == [["up", "-d", "--no-deps", "--force-recreate", "app"],
				                                        ["up", "-d", "--no-deps", "caddy"]]
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""");
	}

	@Test
	@DisplayName("GH424-INT003: 1단계 형식 TLS 파일이 남은 호스트의 rollback은 SSM 없이 app을 되돌리고 루프백 하나로 게시한다")
	void stageOneHostRollbackPublishesLoopback() throws Exception {
		run("""
				host = Sandbox("stage1-rollback")
				before = host.effective()
				success(host.deploy(image_a))
				pair_a = host.pair()
				host.secrets("B")
				success(host.deploy(image_b))
				assert host.backup() == pair_a
				stage1 = write_stage1_tls(host)
				reads = len([event for event in host.events() if "get-parameter" in event])
				host.control["aws_failure"] = True
				host.plan_probes()
				result = host.deploy(image_a, rollback=True)
				success(result)
				assert "runtime tls SKIPPED" not in result.stdout
				assert len([event for event in host.events() if "get-parameter" in event]) == reads
				assert host.pair() == pair_a
				config = assert_tls_deployment(host, fixture_domain, before["services"]["db"])
				assert config["services"]["app"]["image"] == image_a
				assert app_publish(config) == LOOPBACK
				files = host.tls_files()
				assert files["compose.tls.yaml"] != stage1["compose.tls.yaml"]
				assert files["tls.env"] == stage1["tls.env"] and files["Caddyfile"] == stage1["Caddyfile"]
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""");
	}

	// TF-002: 인용 문자열과 주석을 먼저 구분하고, 괄호 안의 자식은 부모의 직접 선언에서 분리한다.
	private static final String HCL_BLOCKS = """
			import re
			from pathlib import Path

			token = re.compile(r'"(?:\\\\.|[^"\\\\\\n])*"|#[^\\n]*|//[^\\n]*|/\\*.*?\\*/|/\\*|\\*/|[\\w.-]+|.', re.S)
			closing = {"{": "}", "[": "]", "(": ")"}
			def statements(text):
			    stack = []
			    rows, row = [], []
			    for part in token.findall(text + "\\n"):
			        assert part not in ('"', '/*', '*/'), "unterminated HCL string or comment"
			        if part.startswith(("#", "//", "/*")) or part in " \\t\\r":
			            continue
			        if part in closing:
			            stack.append((part, rows, row))
			            rows, row = [], []
			        elif part in closing.values():
			            assert stack and closing[stack[-1][0]] == part, "unbalanced HCL"
			            children = rows + ([row] if row else [])
			            opener, rows, row = stack.pop()
			            row.append((opener, children))
			        elif part == "\\n":
			            if row:
			                rows.append(row)
			                row = []
			        else:
			            row.append(part)
			    assert not stack, "unclosed HCL block"
			    return rows

			def block(rows, *header):
			    matches = [row[len(header):] for row in rows if row[:len(header)] == list(header)]
			    assert len(matches) == 1, header
			    group, = matches[0]
			    assert isinstance(group, tuple) and group[0] == "{", header
			    return group[1]

			def value(rows, key):
			    matches = [row[1:] for row in rows if row[0] == key]
			    assert len(matches) == 1 and matches[0][:1] == ["="], key
			    return matches[0][1:]
			""";

	@Test
	@DisplayName("GH436-TF002: 실제 root의 SSM ARN 12개·두 OTP 삭제 보호와 instance 정책 부착을 검증한다")
	void terraformParameterWiringAndOtpProtection() throws Exception {
		runPython(HCL_BLOCKS + """
				root = statements(Path("infra/environments/dev/test-server/main.tf").read_text())
				module = statements(Path("infra/modules/app-server/main.tf").read_text())
				for label in ('"operator_otp_current_key_id"', '"operator_otp_current_key"'):
				    resource = block(root, "resource", '"aws_ssm_parameter"', label)
				    assert value(block(resource, "lifecycle"), "prevent_destroy") == ["true"], label

				server = block(root, "module", '"app_server"')
				assert value(server, "source") == ['"../../../modules/app-server"'], "app_server source"
				group, = value(server, "ssm_parameter_arns")
				assert isinstance(group, tuple) and group[0] == "[", "expected direct ARN list"
				items = [part for row in group[1] for part in row]
				assert all(part == "," for part in items[1::2]), "expected comma-separated references"
				expected = {
				    "db_password", "auth_token_secret", "push_token_current_key_id",
				    "push_token_current_encryption_key", "push_token_fingerprint_key", "push_fcm_project_id",
				    "push_fcm_credential_json", "coordinate_current_key_id", "coordinate_current_key",
				    "operator_otp_current_key_id", "operator_otp_current_key", "tls_domain"}
				assert len(items[::2]) == 12 and set(items[::2]) == {
				    "aws_ssm_parameter." + name + ".arn" for name in expected}, "root SSM references"
				policy = block(module, "resource", '"aws_iam_role_policy"', '"instance"')
				assert value(policy, "role") == ["aws_iam_role.instance.id"], "instance role"
				assert value(policy, "policy") == ["data.aws_iam_policy_document.instance_permissions.json"], "policy"
				""");
	}

	private void run(String scenario) throws Exception {
		runPython(SANDBOX + scenario);
	}

	private void runPython(String script) throws Exception {
		runPython(temporary, script);
	}

	static void runPython(Path temporary, String script) throws Exception {
		Path output = temporary.resolve("python-output");
		ProcessBuilder builder = new ProcessBuilder("python3", "-c", script, temporary.toString());
		String path = builder.environment().get("PATH");
		String compose = builder.environment().get("QELLO_TEST_COMPOSE");
		builder.environment().clear();
		builder.environment().put("PATH", path);
		builder.environment().put("HOME", System.getProperty("user.home"));
		if (compose != null) {
			builder.environment().put("QELLO_TEST_COMPOSE", compose);
		}
		Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
		try {
			assertEquals(0, process.onExit().get(180, TimeUnit.SECONDS).exitValue(), () -> {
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
