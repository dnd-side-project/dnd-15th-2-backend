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
 * </pre>
 */
class PushSecretDeploymentIntegrationTest {

	@TempDir
	Path temporary;

	// 별도 helper 파일 없이 실제 호스트 프로세스와 workflow 전달을 같은 격리 경계에서 실행한다.
	private static final String SANDBOX = """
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
			operator_keys = (
			    "QELLO_OPERATOR_OTP_CURRENT_KEY_ID", "QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64",
			    "QELLO_AUTH_OPERATOR_SEED_LOGIN_ID", "QELLO_AUTH_OPERATOR_SEED_PASSWORD",
			    "QELLO_AUTH_OPERATOR_SEED_TOTP_SECRET")
			operator_suffixes = (
			    "operator-otp-current-key-id", "operator-otp-current-key", "operator-seed-login-id",
			    "operator-seed-password", "operator-seed-totp-secret")
			seed_constants = {
			    "QELLO_AUTH_OPERATOR_SEED_ENABLED": "false", "QELLO_AUTH_OPERATOR_SEED_NICKNAME": "qello-operator",
			    "QELLO_AUTH_OPERATOR_SEED_COARSE_REGION_CODE": "KR", "QELLO_AUTH_OPERATOR_SEED_LOCALE": "ko-KR",
			    "QELLO_AUTH_OPERATOR_SEED_TIMEZONE": "Asia/Seoul"}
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
			base_env = ("APP_IMAGE='" + image_a + "'\\nSPRING_PROFILES_ACTIVE=test\\n"
			            "QELLO_DB_NAME=qello\\nQELLO_DB_USERNAME=qello\\n"
			            "QELLO_DB_PASSWORD=fixture-db\\nQELLO_MEDIA_BUCKET=fixture-bucket\\n"
			            "QELLO_AUTH_ACCESS_TOKEN_SECRET=fixture-auth\\n"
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
			failures = list(control.get("rename_failures", []))
			def replace(source, destination):
			    source, destination = Path(source), Path(destination)
			    operation = (source.parent.name + "/" + destination.name
			                 if source.parent.name in ("next", "restore", "interrupted")
			                 else destination.name)
			    if operation in failures:
			        failures.remove(operation)
			        raise OSError("injected rename failure")
			    return real_replace(source, destination)
			os.replace = replace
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
			        sys.stdout.buffer.write(result.stdout)
			        sys.stderr.buffer.write(result.stderr)
			        sys.exit(result.returncode)
			    # Caddy 컨테이너 수명만 모사한다. Compose처럼 서비스 정의(env_file 값 포함)가 바뀌거나
			    # 컨테이너가 없을 때만 새로 만들고, caddy_recreate로 재생성 여부를 강제할 수 있다.
			    containers_path = root / "containers.json"
			    containers = json.loads(containers_path.read_text()) if containers_path.exists() else {}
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
			            containers["caddy"] = {"id": "caddy-" + str(containers["serial"]), "fingerprint": fingerprint}
			            containers_path.write_text(json.dumps(containers))
			        sys.exit(0)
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
			        if outcome != "ok":
			            # 실제 curl처럼 오류에 호스트 이름을 담아, 런타임이 이 출력을 버리는지 확인한다.
			            host = args[args.index("--resolve") + 1].split(":", 1)[0]
			            print("curl: (60) certificate problem for " + host + " " + control["sentinel"], file=sys.stderr)
			            sys.exit(60)
			        print('{"status":"UP"}')
			        sys.exit(0)
			    if control.get("health_failure"):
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
			        (self.root / "compose.yaml").write_text(
			            compose.replace("$${", "${").replace("${app_port}", "8080"))
			        if existing:
			            (self.root / ".env").write_text(base_env)
			        self.env = {
			            "PATH": str(self.bin) + os.pathsep + os.environ["PATH"], "HOME": str(self.root),
			            "QELLO_SANDBOX": str(self.root),
			            "QELLO_FIXTURE_COMPOSE_COMMAND": json.dumps(compose_command),
			            "APP_IMAGE": "fixture.invalid/polluted:parent",
			            **{key: "polluted-parent" for key in keys},
			            coordinate_id: "FIXTURE_COORDINATE_PARENT_ID",
			            coordinate_key: base64.b64encode(bytes(range(192, 224))).decode(),
			            **{key: "polluted-parent" for key in (*operator_keys, *seed_constants)},
			            "QELLO_AUTH_OPERATOR_SEED_ENABLED": "true",
			        }

			    def secrets(self, label):
			        credential = {
			            "type": "service_account", "project_id": "fixture-project",
			            "private_key_id": label, "private_key": sentinel + "\\nPEM$\\\\'\\\"\\nEND\\n",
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
			            base64.b64encode(hashlib.sha256(("otp-" + label).encode()).digest()).decode(),
			            "fixture-operator-" + label.lower(), "FIXTURE_LEAK_400_PW_" + label + "_a9$'x",
			            base64.b32encode(hashlib.sha256(("totp-" + label).encode()).digest()[:20]).decode())))
			        self.control["parameters"].update(zip(operator_suffixes, (self.values[key] for key in operator_keys)))
			        self.secret_sentinels.extend(self.values[operator_keys[index]] for index in (1, 3, 4))
			        self.control["secret_sentinels"] = self.secret_sentinels
			        self.control["parameters"].update({
			            "db-password": "fixture-db", "auth-token": "fixture-auth",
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
			        # 도메인 원문과 고유 label은 tls.env, 가짜 SSM 저장소, 가짜 도구 호출 기록에만 허용한다.
			        label = domain.split(".", 1)[0]
			        for text in (result.stdout, result.stderr):
			            assert domain not in text and label not in text, "domain leaked in output"
			        allowed = {"tls.env", "fixture.json", "effects.jsonl"}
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
			        for key in keys[:4]:
			            assert actual[key] == self.values[key], key
			        assert json.loads(actual[keys[4]]) == json.loads(self.values[keys[4]])
			        overlay = yaml.safe_load((self.root / "compose.push.yaml").read_text())
			        for key in (coordinate_id, coordinate_key):
			            assert actual.get(key) == self.values[key], "coordinate effective value mismatch: " + key
			            assert self.pair()[".env"].count(key + "=") == 1, "duplicate coordinate assignment"
			            assert overlay["services"]["app"]["environment"][key] == "${" + key + ":?required}"
			        expected = {**{key: self.values[key] for key in operator_keys}, **seed_constants}
			        for key, value in expected.items():
			            assert actual.get(key) == value, "operator effective value mismatch: " + key
			            assert self.pair()[".env"].count(key + "=") == 1, "duplicate operator assignment: " + key
			            assert overlay["services"]["app"]["environment"][key] == "${" + key + ":?required}"
			        assert actual["QELLO_AUTH_OPERATOR_SEED_ENABLED"] == "false"
			        assert set(overlay["services"]["app"]["environment"]) == {
			            *keys, coordinate_id, coordinate_key, *expected}, "unexpected override keys"

			def success(result):
			    assert result.returncode == 0, result.stdout + result.stderr

			def failure(result, stage):
			    assert result.returncode == 1, result.stdout + result.stderr
			    assert "[qello] runtime " + stage + " FAILED" in result.stderr, result.stderr

			def boot_source(sandbox):
			    variables = {
			        "aws_region": "fixture-region", "ecr_registry": registry,
			        "ecr_repository_name": "app", "app_image_tag": "b" * 40, "app_port": 8080,
			        "media_bucket_name": "fixture-bucket", "spring_profiles_active": "test",
			        "compose_version": "v2.29.7", "db_password_parameter_name": "/fixture/db-password",
			        "auth_token_secret_parameter_name": "/fixture/auth-token",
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
			            "operator_otp_current_key_id_parameter_name", "operator_otp_current_key_parameter_name",
			            "operator_seed_login_id_parameter_name", "operator_seed_password_parameter_name",
			            "operator_seed_totp_secret_parameter_name"), operator_suffixes):
			        variables[name] = "/fixture/" + suffix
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
			    overlay = yaml.safe_load(files["compose.tls.yaml"])
			    env_file = overlay["services"]["caddy"]["env_file"]
			    assert env_file == [str(host.root / "tls.env")] and os.path.isabs(env_file[0])
			    config = host.effective(tls=True)
			    caddy, app = config["services"]["caddy"], config["services"]["app"]
			    edge = config["networks"]["edge"]
			    assert caddy["image"] == namespace["CADDY_IMAGE"]
			    assert re.fullmatch(r"public\\.ecr\\.aws/docker/library/caddy:[0-9]+\\.[0-9]+\\.[0-9]+@sha256:[0-9a-f]{64}",
			                        caddy["image"]), caddy["image"]
			    published = {(name, port.get("target"), str(port.get("published")), port.get("protocol"), port.get("host_ip"))
			                 for name, service in config["services"].items() for port in service.get("ports", [])}
			    # 1단계: caddy는 443/tcp 하나만, app은 기존 0.0.0.0:8080 게시를 유지한다. 80은 어디에도 없다.
			    assert published == {("caddy", 443, "443", "tcp", None), ("app", 8080, "8080", "tcp", None)}, published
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
	@DisplayName("INT001: 기존 설정과 DB를 보존하고 push·좌표·운영자 값과 시드 상수 및 파일 권한을 게시한다")
	void existingHostDeployment() throws Exception {
		run("""
				host = Sandbox("existing")
				before = host.effective()
				original = host.pair()
				success(host.deploy())
				host.assert_push()
				actual = host.effective()
				assert host.env["QELLO_AUTH_OPERATOR_SEED_ENABLED"] == "true"
				for key in (*operator_keys, *seed_constants):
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
				    "/fixture/operator-otp-current-key", "/fixture/operator-seed-login-id",
				    "/fixture/operator-seed-password", "/fixture/operator-seed-totp-secret",
				    "/fixture/tls-domain",
				])
				assert not list((host.root / ".runtime").glob("stage-*"))
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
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
		run("fields = (0, 1)\n" + operatorFailureScenario());
	}

	@Test
	@DisplayName("INT015: 운영자 시드 login ID·비밀번호의 조회 누락·빈 값·NUL·규칙 위반은 게시 전에 실패하고 기존 세트를 보존한다")
	void operatorSeedCredentialFailuresPreservePublishedPair() throws Exception {
		run("fields = (2, 3)\n" + operatorFailureScenario());
	}

	@Test
	@DisplayName("INT016: 운영자 TOTP secret의 조회 누락·빈 값·NUL·Base32 형식·길이 오류는 게시 전에 실패하고 기존 세트를 보존한다")
	void operatorTotpFailuresPreservePublishedPair() throws Exception {
		run("fields = (4,)\n" + operatorFailureScenario());
	}

	// 한 호스트에서 실패를 누적해 같은 게시 세트가 매 실패 뒤에도 보존되는지 본다. 필드별로 나눠 시간 제한 안에 둔다.
	private String operatorFailureScenario() {
		return """
				host = Sandbox("operator-failure")
				success(host.deploy())
				before, backup = host.pair(), host.backup()
				starts = len([event for event in host.events() if "up" in event])
				host.secrets("changed")
				valid = copy.deepcopy(host.values)
				totp = valid[operator_keys[4]]
				cases = []
				for field in fields:
				    cases.append({"parameter_errors": {operator_suffixes[field]: "ParameterNotFound"}})
				    for value in ("", "\\0"):
				        cases.append({"responses": {operator_suffixes[field]: {"Parameter": {"Value": value}}}})
				for field, value in (
				        (0, "한" * 85 + "a"), (1, "invalid-base64"), (1, base64.b64encode(bytes(range(31))).decode()),
				        (1, valid[keys[1]]), (1, valid[keys[2]]), (1, valid[coordinate_key]),
				        (2, "Fixture-operator"), (2, " fixture-operator"), (2, "a" * 51),
				        (3, "abcdefghijkl"), (3, "Abcde1!"), (3, "Pässwort-123"), (3, "Aa1!" * 18 + "A"),
				        (3, valid[operator_keys[2]].upper()),
				        (4, base64.b32encode(bytes(range(19))).decode()), (4, "0" + totp[1:]),
				        (4, totp[:16] + "=" + totp[16:])):
				    if field in fields:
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
				""";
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
	@DisplayName("INT005: 실제 부팅과 workflow SSM 전달이 같은 push·좌표·운영자 환경 값과 시드 상수를 생성하고 누출하지 않는다")
	void bootAndWorkflowConverge() throws Exception {
		run("""
				boot = Sandbox("boot", existing=False)
				existing = Sandbox("workflow")
				source, compressed = boot_source(boot)
				success(boot.host(source))
				success(existing.workflow())
				boot.assert_push()
				existing.assert_push()
				boot_environment = boot.effective()["services"]["app"]["environment"]
				host_environment = existing.effective()["services"]["app"]["environment"]
				compared = (*keys, coordinate_id, coordinate_key, *operator_keys, *seed_constants)
				assert {key: boot_environment[key] for key in compared} == {
				    key: host_environment[key] for key in compared}
				assert {key: boot_environment[key] for key in seed_constants} == seed_constants
				assert len(compressed) <= 16384
				assert boot.effective()["services"]["app"]["image"] == image_b
				boot.safe_files()
				existing.safe_files()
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
				        {"parameter_errors": {"operator-seed-password": "AccessDenied"}},
				        {"malformed_parameters": ["operator-seed-totp-secret"]},
				        {"responses": {"operator-seed-password": {"Parameter": {"Value": "Abcde1!"}}}},
				        {"published_config_failure": True})):
				    host = Sandbox("redaction-" + str(index))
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
				assert not any(key in restored for key in (*operator_keys, *seed_constants))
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
				host.secrets("round-trip")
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
	@DisplayName("INT008: 실제 Terraform gzip 부팅 payload와 workflow 호스트 payload가 동일 런타임을 전달한다")
	void terraformGzipAndBothDeliveryPaths() throws Exception {
		run("""
				boot = Sandbox("rendered-boot", existing=False)
				existing = Sandbox("delivered-host")
				source, compressed = boot_source(boot)
				assert len(compressed) <= 16384
				assert sentinel.encode() not in gzip.decompress(compressed)
				success(boot.host(source))
				success(existing.workflow())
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
				# 검증 단계의 Compose는 staging의 tls.env를 읽고, 게시 뒤에는 ROOT의 tls.env를 읽는다.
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
				    (8080, "8080", None)]
				# 같은 실패 조건의 다음 일반 배포는 pending 거부(recovery) 없이 app을 다시 커밋한다.
				host.secrets("next")
				host.plan_probes(default="fail")
				result = host.deploy(image_c)
				failure(result, "tls")
				assert "runtime recovery FAILED" not in result.stderr
				assert host.effective()["services"]["app"]["image"] == image_c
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
				assert [event[-2:] for event in between if event[0] == "docker"] == [["restart", "caddy"]], between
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
				assert not (host.root / ".runtime/pending.json").exists()
				host.safe_files()
				""");
	}

	private void run(String scenario) throws Exception {
		Path output = temporary.resolve("python-output");
		ProcessBuilder builder = new ProcessBuilder("python3", "-c", SANDBOX + scenario, temporary.toString());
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
