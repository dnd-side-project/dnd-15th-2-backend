#!/bin/bash
# D-8: ClamAV 1.4 설치, 구성과 운영 상태 판정. SSM State Manager가 root로 매일 실행하며 모든 단계는 멱등이다.
# 출력은 SSM 콘솔 한도(2,500자) 안에 둔다. 파일 경로와 환경 변수를 출력하지 않고 set -x를 쓰지 않는다.
# SSM 문서가 줄 단위 배열로 이 파일을 싣는다. 빈 문자열 원소를 피하려고 빈 줄을 두지 않고 구분은 주석으로 한다.
# 구성 단계는 실패해도 가능한 범위까지 모두 적용하고, 마지막 판정에서 실패 코드를 모아 종료 상태를 정한다.
set -Eeuo pipefail
umask 022
export LC_ALL=C
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
STATE_DIR=/var/lib/qello-av
FRESH_STATE_DIR=/var/lib/qello-freshclam
LOG_DIR=/var/log/qello-av
CONF_DIR=/etc/qello-av
CLAM_DB_DIR=/var/lib/clamav
CLAM_LOG_DIR=/var/log/clamav
UNIT_DIR=/etc/systemd/system
STATUS_BIN=/usr/local/sbin/qello-av-status
CONFIGURE_LOG=$LOG_DIR/configure.log
SWAP_FILE=/swapfile
SWAP_MIN_FREE_KB=$((4 * 1024 * 1024))
SCAN_STALE_SEC=$((26 * 3600))
SIG_STALE_SEC=$((24 * 3600))
FIRST_RUN=0
DB_OWNER=""
DB_GROUP=""
FRESHCLAM_BIN=""
CLAMSCAN_BIN=""
declare -A CODES=()
DETAILS=()
# 임시 파일은 대상과 같은 파일시스템에 둔다. tmpfs인 /tmp에서 옮기면 원자적 교체가 되지 않는다.
WORK=$(mktemp -d /var/tmp/qello-av-configure.XXXXXX)
cleanup() { rm -rf "$WORK"; }
on_error() { echo "SCRIPT_ERROR rc=$2 line=$1"; }
trap cleanup EXIT
trap 'on_error "$LINENO" "$?"' ERR
add_code() { CODES[$1]=1; }
has_code() { [[ -n "${CODES[$1]:-}" ]]; }
read_epoch() {
  local v=""
  if [ -r "$1" ]; then v=$(tr -dc '0-9' <"$1" | cut -c1-12); fi
  echo "$v"
}
# 내용이 같으면 대상을 건드리지 않는다. 바뀌었으면 timer 재시작 대상으로 표시한다.
write_file() {
  local dest=$1 mode=$2 owner=$3 tmp
  tmp=$(mktemp "$WORK/file.XXXXXX")
  cat >"$tmp"
  if [ -f "$dest" ] && cmp -s "$tmp" "$dest"; then
    rm -f "$tmp"
  else
    mv -f "$tmp" "$dest"
    : >"$WORK/changed"
  fi
  chmod "$mode" "$dest"
  chown "$owner" "$dest"
}
# dnf는 --releasever=latest 트랜잭션을 먼저 --assumeno로 계산한다. clamav1.4*/clamd1.4* 밖의 패키지가
# 끼면 Docker·SSM Agent가 쓰는 라이브러리가 바뀔 수 있어 실행하지 않고 DNF_UNEXPECTED_DEPS로 기록한다.
# 계산 결과를 해석하지 못하면 실행하지 않는 쪽으로 닫는다.
dnf_guarded() {
  local action=$1 plan="" pkgs outside
  shift
  plan=$(dnf --releasever=latest --assumeno "$action" "$@" 2>&1 || true)
  printf '%s\n' "$plan" >>"$CONFIGURE_LOG"
  if grep -q '^Nothing to do' <<<"$plan"; then
    return 0
  fi
  if ! grep -q '^Dependencies resolved' <<<"$plan"; then
    add_code DNF_FAILED
    return 0
  fi
  pkgs=$(awk '/^Transaction Summary/{exit} /^={10,}/{n++; next} n>=2 && /^ [^ ]/{print $1}' <<<"$plan")
  # 트랜잭션은 해석됐는데 패키지 목록을 못 뽑으면 출력 형식이 달라진 것이다. 검사 없이 실행하지 않는다.
  if [ -z "$pkgs" ]; then
    add_code DNF_FAILED
    return 0
  fi
  outside=$(grep -Ev '^(clamav1\.4|clamd1\.4)([-.][A-Za-z0-9._+-]*)?$' <<<"$pkgs" || true)
  if [ -n "$outside" ]; then
    add_code DNF_UNEXPECTED_DEPS
    DETAILS+=("unexpected_packages: $(tr '\n' ' ' <<<"$outside" | cut -c1-300)")
    return 0
  fi
  if ! dnf -y --releasever=latest "$action" "$@" >>"$CONFIGURE_LOG" 2>&1; then
    add_code DNF_FAILED
  fi
}
prepare() {
  if ! id -u qello-av >/dev/null 2>&1; then
    useradd --system --no-create-home --shell /usr/sbin/nologin qello-av
  fi
  install -d -m 0755 -o qello-av -g qello-av "$STATE_DIR" "$LOG_DIR"
  install -d -m 0755 -o root -g root "$CONF_DIR"
  if [ ! -s "$STATE_DIR/installed-at" ]; then
    FIRST_RUN=1
    date +%s >"$STATE_DIR/installed-at"
  fi
}
# 패키지. 설치는 고정 릴리스에서 먼저 시도하고 패키지가 없을 때만 latest 트랜잭션 검사를 거친다.
step_packages() {
  local need=() p
  for p in clamav1.4 clamav1.4-freshclam; do
    if ! rpm -q "$p" >/dev/null 2>&1; then need+=("$p"); fi
  done
  if [ "${#need[@]}" -gt 0 ]; then
    if ! dnf -y install "${need[@]}" >>"$CONFIGURE_LOG" 2>&1; then
      dnf_guarded install "${need[@]}"
    fi
  fi
  if rpm -q clamav1.4 >/dev/null 2>&1; then
    dnf_guarded upgrade 'clamav1.4*'
  fi
  if [ "$FIRST_RUN" -eq 1 ]; then
    echo "INSTALLED $(rpm -q --qf '%{NAME}-%{VERSION}-%{RELEASE}' clamav1.4 2>/dev/null || echo clamav1.4-missing)"
  fi
  CLAMSCAN_BIN=$(command -v clamscan || true)
  FRESHCLAM_BIN=$(command -v freshclam || true)
  if [ -z "$CLAMSCAN_BIN" ] || [ -z "$FRESHCLAM_BIN" ]; then add_code CLAM_BINARY_MISSING; fi
}
# 백신 전용 스왑. 앱·DB가 있는 system.slice와 user.slice는 스왑을 못 쓰게 막아 좌표가 디스크에 남지 않게 한다.
step_memory() {
  local avail_kb active s
  write_file /etc/sysctl.d/90-qello-swappiness.conf 0644 root:root <<'EOF'
vm.swappiness=10
EOF
  sysctl -q -w vm.swappiness=10 >/dev/null
  for s in system user; do
    install -d -m 0755 -o root -g root "$UNIT_DIR/$s.slice.d"
    write_file "$UNIT_DIR/$s.slice.d/50-qello-noswap.conf" 0644 root:root <<'EOF'
[Slice]
MemorySwapMax=0
EOF
  done
  write_file "$UNIT_DIR/qello-av.slice" 0644 root:root <<'EOF'
[Unit]
Description=Qello antivirus workloads
[Slice]
EOF
  active=$(swapon --noheadings --show=NAME || true)
  if ! grep -qx "$SWAP_FILE" <<<"$active"; then
    if [ ! -f "$SWAP_FILE" ]; then
      avail_kb=$(df -Pk / | awk 'NR==2{print $4}')
      if [ "$avail_kb" -lt "$SWAP_MIN_FREE_KB" ]; then
        add_code ROOT_DISK_LOW
        return 0
      fi
      rm -f "$SWAP_FILE.tmp"
      install -m 0600 -o root -g root /dev/null "$SWAP_FILE.tmp"
      dd if=/dev/zero of="$SWAP_FILE.tmp" bs=1M count=2048 status=none
      mkswap "$SWAP_FILE.tmp" >>"$CONFIGURE_LOG" 2>&1
      mv -f "$SWAP_FILE.tmp" "$SWAP_FILE"
    fi
    chmod 0600 "$SWAP_FILE"
    chown root:root "$SWAP_FILE"
    if ! swapon "$SWAP_FILE" >>"$CONFIGURE_LOG" 2>&1; then
      add_code SWAP_SETUP_FAILED
      return 0
    fi
  fi
  if ! grep -qE "^${SWAP_FILE}[[:space:]]" /etc/fstab; then
    if [ -n "$(tail -c1 /etc/fstab)" ]; then echo >>/etc/fstab; fi
    echo "$SWAP_FILE none swap sw 0 0" >>/etc/fstab
  fi
}
# 시그니처 업데이트. DB 소유 사용자는 패키지가 만든 /var/lib/clamav 소유자를 따른다.
step_freshclam() {
  local unit
  if [ -z "$FRESHCLAM_BIN" ]; then return 0; fi
  DB_OWNER=$(stat -c %U "$CLAM_DB_DIR" 2>/dev/null || true)
  if [ -z "$DB_OWNER" ] || [ "$DB_OWNER" = root ] || [ "$DB_OWNER" = UNKNOWN ] || ! id -u "$DB_OWNER" >/dev/null 2>&1; then
    DB_OWNER=""
    add_code CLAM_DB_OWNER_MISSING
    return 0
  fi
  DB_GROUP=$(id -gn "$DB_OWNER")
  while IFS= read -r unit; do
    if [ -n "$unit" ] && { systemctl is-enabled --quiet "$unit" 2>/dev/null || systemctl is-active --quiet "$unit" 2>/dev/null; }; then
      systemctl disable --now "$unit" >>"$CONFIGURE_LOG" 2>&1 || echo "PACKAGED_FRESHCLAM_UNIT_NOT_DISABLED"
    fi
  done < <(rpm -ql clamav1.4-freshclam 2>/dev/null | sed -n 's|.*/\([^/]*\.\(service\|timer\)\)$|\1|p')
  install -d -m 0755 -o "$DB_OWNER" -g "$DB_GROUP" "$CLAM_LOG_DIR"
  if [ ! -e "$CLAM_LOG_DIR/freshclam.log" ]; then
    install -m 0640 -o "$DB_OWNER" -g "$DB_GROUP" /dev/null "$CLAM_LOG_DIR/freshclam.log"
  fi
  write_file "$CONF_DIR/freshclam.conf" 0644 root:root <<EOF
DatabaseDirectory $CLAM_DB_DIR
UpdateLogFile $CLAM_LOG_DIR/freshclam.log
LogFileMaxSize 0
LogTime yes
DatabaseOwner $DB_OWNER
DatabaseMirror database.clamav.net
TestDatabases no
Foreground yes
ConnectTimeout 30
ReceiveTimeout 120
EOF
  # 성공 시각 파일은 StateDirectory에 둔다. 검사 서비스의 StateDirectory가 /var/lib/qello-av 소유권을 되돌리므로 같은 디렉터리를 공유하지 않는다.
  write_file /usr/local/sbin/qello-freshclam-record 0755 root:root <<'EOF'
#!/bin/bash
set -eu
STATE=/var/lib/qello-freshclam
date +%s >"$STATE/ok.tmp"
mv -f "$STATE/ok.tmp" "$STATE/ok"
EOF
  write_file "$UNIT_DIR/qello-freshclam.service" 0644 root:root <<EOF
[Unit]
Description=Qello ClamAV signature update
Wants=network-online.target
After=network-online.target
[Service]
Type=oneshot
User=$DB_OWNER
NoNewPrivileges=yes
ProtectSystem=strict
ReadWritePaths=$CLAM_DB_DIR $CLAM_LOG_DIR
StateDirectory=qello-freshclam
Slice=qello-av.slice
MemoryMax=1G
TimeoutStartSec=30min
ExecStart=$FRESHCLAM_BIN --config-file=$CONF_DIR/freshclam.conf
ExecStart=/usr/local/sbin/qello-freshclam-record
EOF
  write_file "$UNIT_DIR/qello-freshclam.timer" 0644 root:root <<'EOF'
[Unit]
Description=Qello ClamAV signature update every 2 hours
[Timer]
OnBootSec=10min
OnCalendar=*-*-* 00/2:17:00
RandomizedDelaySec=5min
Persistent=true
Unit=qello-freshclam.service
[Install]
WantedBy=timers.target
EOF
}
# 정기 검사. 비특권 사용자에 CAP_DAC_READ_SEARCH만 주고 네트워크를 끊는다.
step_clamscan() {
  if [ -z "$CLAMSCAN_BIN" ]; then return 0; fi
  # 검사 서비스는 ProtectSystem=strict라 /tmp에도 쓸 수 없다. 압축 해제 임시 경로를 상태 디렉터리로 돌린다.
  sed -e "s|@CLAMSCAN_BIN@|$CLAMSCAN_BIN|g" <<'EOF' | write_file /usr/local/sbin/qello-clamscan 0755 root:root
#!/bin/bash
set -u
umask 027
STATE=/var/lib/qello-av
targets=(/ /tmp)
if [ -d /data ]; then targets+=(/data); fi
mkdir -p "$STATE/tmp"
exec @CLAMSCAN_BIN@ -r --infected --cross-fs=no --max-filesize=100M --max-scansize=400M \
  --database=/var/lib/clamav --tempdir="$STATE/tmp" --log=/var/log/qello-av/scan.log \
  --exclude-dir='^/proc(/|$)' --exclude-dir='^/sys(/|$)' --exclude-dir='^/dev(/|$)' --exclude-dir='^/run(/|$)' \
  --exclude-dir='^/data/postgres(/|$)' --exclude-dir='^/var/lib/clamav(/|$)' --exclude-dir='^/var/lib/qello-av/tmp(/|$)' \
  --exclude='^/swapfile$' "${targets[@]}"
EOF
  write_file /usr/local/sbin/qello-clamscan-record 0755 root:root <<'EOF'
#!/bin/bash
set -u
STATE=/var/lib/qello-av
LOG=/var/log/qello-av/scan.log
now=$(date +%s)
result=error
case "${SERVICE_RESULT:-}" in
  success) if [ "${EXIT_CODE:-}" = exited ] && [ "${EXIT_STATUS:-}" = 0 ]; then result=clean; fi ;;
  exit-code) if [ "${EXIT_STATUS:-}" = 1 ]; then result=infected; fi ;;
  timeout) result=timeout ;;
  oom-kill) result=oom ;;
esac
infected=0
if [ "$result" = infected ]; then
  infected=$(sed -n 's/^Infected files: \([0-9][0-9]*\).*/\1/p' "$LOG" 2>/dev/null | tail -n 1)
  infected=${infected:-0}
fi
tmp=$(mktemp "$STATE/.last-scan.XXXXXX") || exit 0
printf 'time=%s result=%s infected=%s\n' "$now" "$result" "$infected" >"$tmp"
chmod 0644 "$tmp"
mv -f "$tmp" "$STATE/last-scan"
if [ "$result" = clean ] || [ "$result" = infected ]; then
  printf '%s\n' "$now" >"$STATE/last-ok.tmp"
  mv -f "$STATE/last-ok.tmp" "$STATE/last-ok"
fi
exit 0
EOF
  write_file "$UNIT_DIR/qello-clamscan.service" 0644 root:root <<'EOF'
[Unit]
Description=Qello ClamAV daily scan
[Service]
Type=oneshot
User=qello-av
AmbientCapabilities=CAP_DAC_READ_SEARCH
CapabilityBoundingSet=CAP_DAC_READ_SEARCH
PrivateNetwork=yes
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=read-only
ReadWritePaths=/var/lib/qello-av /var/log/qello-av
ProtectKernelModules=yes
ProtectKernelTunables=yes
ProtectKernelLogs=yes
ProtectControlGroups=yes
RestrictSUIDSGID=yes
Slice=qello-av.slice
Nice=19
IOSchedulingClass=idle
CPUQuota=50%
MemoryHigh=1G
MemoryMax=1536M
MemorySwapMax=2G
OOMScoreAdjust=1000
TimeoutStartSec=4h
StateDirectory=qello-av
LogsDirectory=qello-av
ExecStart=/usr/local/sbin/qello-clamscan
ExecStopPost=/usr/local/sbin/qello-clamscan-record
EOF
  write_file "$UNIT_DIR/qello-clamscan.timer" 0644 root:root <<'EOF'
[Unit]
Description=Qello ClamAV daily scan
[Timer]
OnCalendar=*-*-* 03:30:00 Asia/Seoul
RandomizedDelaySec=10min
Persistent=true
Unit=qello-clamscan.service
[Install]
WantedBy=timers.target
EOF
}
# 로그 보존은 주 1회 12주다. logrotate가 없으면 로그가 디스크를 채우므로 같은 릴리스에서 설치한다.
step_logrotate() {
  if ! command -v logrotate >/dev/null 2>&1; then
    if ! dnf -y install logrotate >>"$CONFIGURE_LOG" 2>&1; then add_code LOGROTATE_MISSING; fi
  fi
  {
    cat <<'EOF'
/var/log/qello-av/*.log {
    weekly
    rotate 12
    compress
    missingok
    notifempty
    create 0640 qello-av qello-av
}
EOF
    if [ -n "$DB_OWNER" ]; then
      cat <<EOF
$CLAM_LOG_DIR/freshclam.log {
    weekly
    rotate 12
    compress
    missingok
    notifempty
    create 0640 $DB_OWNER $DB_GROUP
}
EOF
    fi
  } | write_file /etc/logrotate.d/qello-av 0644 root:root
  if systemctl cat logrotate.timer >/dev/null 2>&1; then
    if ! systemctl enable --now logrotate.timer >>"$CONFIGURE_LOG" 2>&1; then add_code LOGROTATE_MISSING; fi
  fi
}
step_status_tool() {
  write_file "$STATUS_BIN" 0755 root:root <<'EOF'
#!/bin/bash
set -u
export LC_ALL=C
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
STATE=/var/lib/qello-av
FRESH=/var/lib/qello-freshclam
kst() {
  if [[ "${1:-}" =~ ^[0-9]+$ ]]; then TZ=Asia/Seoul date -d "@$1" '+%Y-%m-%d %H:%M:%S KST'; else echo none; fi
}
epoch() {
  local v=""
  if [ -r "$1" ]; then v=$(tr -dc '0-9' <"$1"); fi
  echo "$v"
}
next() {
  local v
  v=$(systemctl show "$1" -p NextElapseUSecRealtime --value 2>/dev/null)
  if [ -z "$v" ] || [ "$v" = n/a ]; then echo none; return; fi
  TZ=Asia/Seoul date -d "$v" '+%Y-%m-%d %H:%M:%S KST' 2>/dev/null || echo "$v"
}
version_line=$(clamscan --version 2>/dev/null | head -n 1)
IFS=/ read -r engine sigver sigdate <<<"$version_line"
echo "engine: ${engine:-not installed}"
echo "signature_version: ${sigver:-unknown}"
echo "signature_date: ${sigdate:-unknown}"
echo "freshclam_last_success: $(kst "$(epoch "$FRESH/ok")")"
echo "freshclam_next_run: $(next qello-freshclam.timer)"
echo "scan_next_run: $(next qello-clamscan.timer)"
line=$(cat "$STATE/last-scan" 2>/dev/null)
result=$(sed -n 's/.*result=\([a-z]*\).*/\1/p' <<<"$line")
infected=$(sed -n 's/.*infected=\([0-9]*\).*/\1/p' <<<"$line")
finished=$(sed -n 's/.*time=\([0-9]*\).*/\1/p' <<<"$line")
echo "scan_last_ok: $(kst "$(epoch "$STATE/last-ok")")"
echo "scan_last_result: ${result:-none} (infected files: ${infected:-n/a}, finished: $(kst "$finished"))"
state=$(systemctl is-active qello-clamscan.service 2>/dev/null)
if [ "$state" = activating ]; then echo "scan_running: yes"; fi
EOF
}
# 단위 파일을 반영하고 timer를 켠다. 파일이 바뀐 경우에만 실행 중인 timer를 다시 읽힌다.
step_enable() {
  local t
  # timer가 켜지지 않으면 검사와 업데이트가 멈추므로 종료하지 않고 TIMER_ENABLE_FAILED로 기록해 판정까지 진행한다.
  if ! systemctl daemon-reload >>"$CONFIGURE_LOG" 2>&1; then add_code TIMER_ENABLE_FAILED; fi
  for t in qello-clamscan.timer qello-freshclam.timer; do
    if [ -f "$UNIT_DIR/$t" ]; then
      if ! systemctl enable --now "$t" >>"$CONFIGURE_LOG" 2>&1; then add_code TIMER_ENABLE_FAILED; fi
      if [ -e "$WORK/changed" ]; then
        if ! systemctl try-restart "$t" >>"$CONFIGURE_LOG" 2>&1; then add_code TIMER_ENABLE_FAILED; fi
      fi
    fi
  done
}
# 시그니처나 성공 기록이 없으면 즉시 1회 실행한다. 실패는 SIGNATURE_STALE 판정이 잡는다.
step_initial_update() {
  local have_sig=0
  if [ ! -f "$UNIT_DIR/qello-freshclam.service" ]; then return 0; fi
  if compgen -G "$CLAM_DB_DIR/main.c[lv]d" >/dev/null && compgen -G "$CLAM_DB_DIR/daily.c[lv]d" >/dev/null; then have_sig=1; fi
  if [ "$have_sig" -eq 0 ] || [ ! -s "$FRESH_STATE_DIR/ok" ]; then
    if ! timeout 1800 systemctl start qello-freshclam.service >>"$CONFIGURE_LOG" 2>&1; then
      echo "FRESHCLAM_INITIAL_RUN_FAILED"
    fi
  fi
}
# 참고용 점검. 스왑 제한이 적용되지 않았거나 Docker가 systemd cgroup driver를 쓰지 않으면 SEC-R-08 통제가 약해진다.
notes() {
  local swapmax driver=""
  swapmax=$(systemctl show system.slice -p MemorySwapMax --value 2>/dev/null || true)
  if [ "$swapmax" != 0 ]; then echo "NOTE system_slice_swap_limit=${swapmax:-unknown}"; fi
  if command -v docker >/dev/null 2>&1; then
    driver=$(docker info 2>/dev/null | awk -F': ' '/Cgroup Driver/{print $2}' || true)
    if [ -n "$driver" ] && [ "$driver" != systemd ]; then echo "NOTE docker_cgroup_driver=$driver"; fi
  fi
}
# 판정은 설계 7.3 표 순서다. 구성 단계가 기록한 코드와 상태 파일에서 읽은 코드를 함께 모은다.
evaluate() {
  local now installed last_ok sig_ok result scan_state ref order c status_out
  local out=()
  now=$(date +%s)
  installed=$(read_epoch "$STATE_DIR/installed-at")
  last_ok=$(read_epoch "$STATE_DIR/last-ok")
  sig_ok=$(read_epoch "$FRESH_STATE_DIR/ok")
  result=$(sed -n 's/.*result=\([a-z]*\).*/\1/p' "$STATE_DIR/last-scan" 2>/dev/null || true)
  case "$result" in
    infected) add_code INFECTED ;;
    error | oom | timeout) add_code SCAN_ERROR ;;
  esac
  # 검사가 아직 돌고 있으면 이전 기록이 26시간을 넘어도 지연으로 보지 않는다. 실행 시간은 TimeoutStartSec가 제한한다.
  scan_state=$(systemctl is-active qello-clamscan.service 2>/dev/null || true)
  if [ "$scan_state" != activating ]; then
    ref=${last_ok:-${installed:-$now}}
    if [ $((now - ref)) -gt "$SCAN_STALE_SEC" ]; then add_code SCAN_STALE; fi
  fi
  if [ -z "$sig_ok" ] || [ $((now - sig_ok)) -gt "$SIG_STALE_SEC" ]; then add_code SIGNATURE_STALE; fi
  order=(INFECTED SCAN_ERROR SCAN_STALE SIGNATURE_STALE DNF_UNEXPECTED_DEPS ROOT_DISK_LOW DNF_FAILED SWAP_SETUP_FAILED CLAM_BINARY_MISSING CLAM_DB_OWNER_MISSING LOGROTATE_MISSING TIMER_ENABLE_FAILED)
  for c in "${order[@]}"; do
    if has_code "$c"; then out+=("$c"); fi
  done
  notes
  status_out=$("$STATUS_BIN" 2>&1 || true)
  if [ "${#out[@]}" -gt 0 ]; then
    echo "FAILED ${out[*]}"
    for c in "${DETAILS[@]}"; do echo "$c"; done
    printf '%s\n' "${status_out:0:1800}"
    exit 1
  fi
  echo OK
  printf '%s\n' "${status_out:0:1800}"
}
prepare
step_packages
step_memory
step_freshclam
step_clamscan
step_logrotate
step_status_tool
step_enable
step_initial_update
evaluate
