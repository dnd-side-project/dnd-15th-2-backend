# 백신(보안 프로그램) 운영 절차

위치기반서비스사업 신고서 관리지침 8장·첨부 2 ④의 보안 프로그램 설치·운영 기준을
지키기 위한 절차다. 서버 구성은 설계 보고서 D-8(`docs/reports/infrastructure/gh-393-D-8.md`,
Issue #393)을 따른다.

요구사항은 세 가지다.

- 운영체제별 백신을 설치하고 운영한다.
- 자동 업데이트를 쓰거나 하루 1회 이상 업데이트한다.
- 보안 경보나 업데이트 공지가 있으면 바로 업데이트한다.

## 1. 보안소프트웨어 운영 현황

신고서 표에 옮겨 적는 값이다. 관리자 PC는 2026-12-04 기준 macOS 2대다(D-8 H-6). 제품을 고르면 S/W명을 채운다. Windows PC가 추가되면 Microsoft Defender 바이러스 백신 행을 더한다.

| 대상 | S/W명 | 용도 | 수량 |
| --- | --- | --- | --- |
| 위치정보시스템 서버(AWS EC2, Amazon Linux 2023) | ClamAV 1.4 (freshclam 포함) | 악성코드 정기 검사(매일), 시그니처 자동 업데이트(2시간마다), 엔진 패치 자동 갱신(매일) | 1 |
| 관리자 PC(macOS) | `<선정한 백신 제품명>` | 실시간 감시, 자동 업데이트 | 2 |

운영 환경(C7)이 생기면 서버 행을 환경별로 나눈다.

## 2. 서버 백신(ClamAV)

### 2.1 구성

| 항목 | 내용 |
| --- | --- |
| 설치·구성 | Terraform이 만든 SSM State Manager association이 생성 직후와 매일 06:00 KST(State Manager cron을 UTC로 해석한다는 가정. apply 후 첫 정기 실행 시각으로 확인한다)에 SSM 문서 `…-antivirus`를 실행해 구성을 다시 적용하고 운영 상태를 판정한다 |
| 패키지 | AL2023 `clamav1.4`, `clamav1.4-freshclam`. 매일 최신 AL2023 릴리스의 패치 버전으로 올린다. 다른 패키지가 함께 바뀌는 갱신은 실행하지 않고 실패로 알린다 |
| 시그니처 업데이트 | `qello-freshclam.timer`, 2시간마다(하루 12회), HTTPS, 비특권 사용자 |
| 정기 검사 | `qello-clamscan.timer`, 매일 03:30 KST. 꺼져 있던 동안 놓친 검사는 부팅 후 실행. 전용 사용자 `qello-av`(읽기 권한만), 네트워크 차단 |
| 검사 범위 | 루트 파일시스템, `/tmp`, `/data`(`/data/postgres` 제외). S3 미디어 버킷은 대상이 아니다. 100 MiB 넘는 파일과 400 MiB 넘는 아카이브 내용은 건너뛴다 |
| 탐지 시 동작 | 기록만 한다. 파일을 옮기거나 지우지 않는다 |
| 로그 | `/var/log/clamav/freshclam.log`, `/var/log/qello-av/scan.log`(logrotate 주 1회, 12주 보관). 검사 상태는 `/var/lib/qello-av/`, 시그니처 업데이트 성공 시각은 `/var/lib/qello-freshclam/ok` |
| 메모리 | 백신 전용 스왑 2 GiB. 앱·DB 컨테이너는 스왑을 쓰지 않는다(위치정보가 디스크에 남지 않게) |
| 상태 확인 | `sudo qello-av-status` |

SSM 문서는 콘솔에서 고치지 않는다. 바꿀 일이 있으면 Terraform PR로 고친다. association은 Terraform이 만든 문서 버전만 실행한다.

### 2.2 일상 확인(주 1회)

1. Systems Manager → State Manager에서 association `…-antivirus`의 최근 실행이 Success인지 본다.
2. 실패면 실행 이력의 출력에서 실패 코드를 본다. `INFECTED`는 2.4, 그 밖의 코드는 2.5로 간다.
3. CloudTrail 이벤트 기록(무료 Event history, 90일)에서 이벤트 이름 `UpdateDocument`, `UpdateDocumentDefaultVersion`을 검색해 Terraform apply가 아닌 변경이 없는지 본다.

| 실패 코드 | 뜻 |
| --- | --- |
| `INFECTED` | 마지막 검사에서 감염 파일 발견 |
| `SCAN_ERROR` | 마지막 검사가 오류·메모리 부족·시간 초과로 끝남 |
| `SCAN_STALE` | 마지막 정상 검사가 26시간보다 오래됨 |
| `SIGNATURE_STALE` | 마지막 시그니처 업데이트 성공이 24시간보다 오래됨 |
| `DNF_UNEXPECTED_DEPS` | 엔진 패치에 다른 패키지 갱신이 섞여 실행하지 않음 |
| `ROOT_DISK_LOW` | 스왑을 만들 디스크 여유 부족 |
| `DNF_FAILED` | 패키지 설치·갱신 실패, 또는 dnf 출력을 해석하지 못해 실행하지 않음 |
| `SWAP_SETUP_FAILED` | 백신 전용 스왑 생성·활성화 실패 |
| `CLAM_BINARY_MISSING` | 설치 후 `clamscan`이나 `freshclam`을 찾지 못함 |
| `CLAM_DB_OWNER_MISSING` | 시그니처 디렉터리 소유 사용자를 찾지 못함 |
| `LOGROTATE_MISSING` | logrotate를 설치하지 못함 |
| `TIMER_ENABLE_FAILED` | 업데이트·검사 timer를 켜거나 다시 시작하지 못함 |
| `SCRIPT_ERROR` | 위 코드로 분류되지 않은 스크립트 오류(출력에 줄 번호가 있다) |

판정 출력의 `NOTE` 줄은 실패가 아니다. `system_slice_swap_limit`이나 `docker_cgroup_driver`가 보이면 앱·DB 스왑 차단이 적용되지 않았을 수 있으니 D-8 §4.4를 보고 판단한다.

### 2.3 보안 경보·업데이트 공지 대응

ClamAV 블로그(https://blog.clamav.net/)나 Amazon Linux 보안 공지(https://alas.aws.amazon.com/alas2023.html)에
ClamAV 관련 공지가 나오면 그날 바로 아래 중 하나를 한다.

- 콘솔: State Manager → association 선택 → **Apply association now**. 엔진 패치와 시그니처가 함께 갱신된다.
- Session Manager:

  ```bash
  sudo systemctl start qello-freshclam.service
  sudo qello-av-status
  ```

조치한 날짜와 공지 링크를 Issue 댓글로 남긴다.

### 2.4 감염 파일 탐지 대응

1. `sudo grep FOUND /var/log/qello-av/scan.log`로 파일 경로와 시그니처 이름을 확인한다. 경로는 Issue에 그대로 붙이지 말고 필요한 만큼만 적는다.
2. 오탐 여부를 판단한다. 판단 근거를 Issue로 남긴다.
3. 실제 악성코드면 해당 파일을 지우거나 컨테이너를 다시 만든다. 침해가 의심되면 인스턴스를 새로 만드는
   절차(D-3 §7)를 따르고, 위치정보 침해 여부를 개인정보·위치정보 사고 대응 절차에 따라 판단한다.
4. 처리 후 `sudo systemctl start qello-clamscan.service`로 다시 검사하고, association을 한 번 더 실행해 Success를 확인한다.

### 2.5 업데이트·검사 실패

| 증상 | 확인 | 조치 |
| --- | --- | --- |
| `SIGNATURE_STALE`, freshclam 429 | `freshclam.log` | 요청 과다. 주기를 늘리지 말고 다음 실행을 기다린다 |
| `SIGNATURE_STALE`, freshclam 403 또는 차단 | `freshclam.log`, `clamscan --version` | 엔진 버전이 지원 종료됐거나 오래됐다. association을 다시 실행해 패치를 올린다 |
| `SCAN_ERROR` | `journalctl -u qello-clamscan.service` | 메모리 여유를 기록하고 D-8 §4.3 대안을 다시 검토한다 |
| `SCAN_STALE` | `systemctl list-timers 'qello-*'` | 타이머가 꺼졌거나 서버가 오래 꺼져 있었다. association을 다시 실행한다 |
| `DNF_UNEXPECTED_DEPS` | association 출력의 패키지 목록 | OS 패치(D-3 §7 Patching)와 함께 사람이 처리한다 |
| `ROOT_DISK_LOW` | association 출력 | 이미지 정리나 루트 볼륨 확장을 결정한다 |
| `DNF_FAILED`, `CLAM_BINARY_MISSING`, `LOGROTATE_MISSING` | association 출력, `/var/log/dnf.log` | 저장소 접근(443)과 패키지 이름을 확인하고 association을 다시 실행한다. 반복되면 Issue로 남긴다 |
| `TIMER_ENABLE_FAILED` | `systemctl status 'qello-*.timer'`, `/var/log/qello-av/configure.log` | unit 파일 오류를 확인하고 association을 다시 실행한다. 반복되면 Terraform PR로 고친다 |
| `SWAP_SETUP_FAILED`, `CLAM_DB_OWNER_MISSING`, `SCRIPT_ERROR` | association 출력의 줄 번호 | 호스트 상태를 기록하고 Terraform PR로 스크립트를 고친다 |

### 2.6 증빙 캡처(신고서용)

apply 직후에는 정기 검사가 아직 한 번도 돌지 않았을 수 있다. 캡처 전에 Session Manager에서
`sudo systemctl start qello-clamscan.service`로 검사를 한 번 실행하고, 끝난 뒤 association을 다시 실행해
Success를 확인한다. 검사 중 `systemctl status qello-clamscan.service`의 Memory 값과 `free -m`, 끝난 뒤 `journalctl -u qello-clamscan.service`의 시작·종료 시각을 D-8 §10 실측값으로 기록한다.

| 순서 | 화면 | 보여야 할 내용 |
| --- | --- | --- |
| 1 | Systems Manager → State Manager → association | 이름 `…-antivirus`, 상태 Success, 일정(매일), 최근 실행 이력 |
| 2 | Session Manager 터미널 `sudo qello-av-status` | ClamAV 1.4.x, 시그니처 버전·날짜(당일), 마지막 업데이트 성공 시각, 다음 업데이트·검사 시각, 마지막 정상 검사 시각과 결과(감염 0) |
| 3 | `systemctl list-timers 'qello-*'` | 두 타이머의 다음 실행 시각 |
| 4 | `sudo tail -n 20 /var/log/clamav/freshclam.log` | 최근 업데이트 기록 |

캡처에서 계정 ID, 인스턴스 ID, IP, ARN은 가린다.

### 2.7 제거

association과 문서는 `enable_antivirus = false` PR과 apply로 지운다. 호스트에 남는 구성은 Session Manager에서 정리한다.

```bash
sudo systemctl disable --now qello-freshclam.timer qello-clamscan.timer
sudo rm -f /etc/systemd/system/qello-freshclam.* /etc/systemd/system/qello-clamscan.* /etc/systemd/system/qello-av.slice
sudo rm -f /etc/systemd/system/system.slice.d/50-qello-noswap.conf /etc/systemd/system/user.slice.d/50-qello-noswap.conf
sudo systemctl daemon-reload
sudo rm -f /usr/local/sbin/qello-av-status /usr/local/sbin/qello-clamscan /usr/local/sbin/qello-clamscan-record /usr/local/sbin/qello-freshclam-record
sudo rm -f /etc/logrotate.d/qello-av /etc/sysctl.d/90-qello-swappiness.conf
sudo rm -rf /etc/qello-av /var/lib/qello-av /var/lib/qello-freshclam
sudo dnf -y remove 'clamav1.4*'
sudo swapoff /swapfile && sudo sed -i '\|^/swapfile |d' /etc/fstab && sudo rm -f /swapfile
sudo userdel qello-av
```

## 3. 관리자 PC 백신

### 3.1 대상

위치정보시스템을 관리하는 데 쓰는 PC다. 다음 중 하나라도 하는 PC는 모두 포함한다.

- AWS 콘솔이나 Session Manager로 서버에 접속한다.
- Terraform apply 승인, 배포 workflow 실행 등 GitHub 관리 작업을 한다.
- 운영 DB나 위치정보를 조회한다.

대상 PC 목록(사용자, OS, 백신)은 저장소가 아닌 팀 내부 자산 목록에 두고, 신고서에는 OS별 대수만 적는다.

### 3.2 권장 백신

| OS | 권장 | 비고 |
| --- | --- | --- |
| Windows 10/11 | Microsoft Defender 바이러스 백신(기본 내장) | 추가 비용 없음. 다른 백신을 설치하면 Defender가 꺼질 수 있으니 하나만 쓴다 |
| macOS | 실시간 감시와 자동 업데이트를 지원하고 업무용 사용이 허용되는 제품(예: AhnLab V3 for Mac) | 개인용 무료 백신은 업무 사용을 금지하는 경우가 많다. 약관을 확인한다. macOS 기본 XProtect는 화면으로 상태를 보여 주기 어려워 증빙용으로는 별도 제품을 둔다 |

### 3.3 설치 후 확인(설치 시 1회, 이후 월 1회)

**Windows**

1. 시작 → `Windows 보안` → `바이러스 및 위협 방지`.
2. `바이러스 및 위협 방지 설정 관리`에서 `실시간 보호`가 켬인지 본다.
3. `보호 업데이트`에서 보안 인텔리전스 버전과 마지막 업데이트 시각이 24시간 이내인지 본다. 아니면 `업데이트 확인`을 누른다.
4. PowerShell로도 확인할 수 있다.

   ```powershell
   Get-MpComputerStatus | Select-Object RealTimeProtectionEnabled, AntivirusSignatureVersion, AntivirusSignatureLastUpdated
   ```

**macOS(선정 제품)**

1. 제품 화면에서 실시간 감시가 켜져 있는지 본다.
2. 엔진·시그니처 업데이트 날짜가 24시간 이내인지, 자동 업데이트가 켜져 있는지 본다.
3. 시스템 설정 → 일반 → 소프트웨어 업데이트 → 자동 업데이트에서 `보안 응답 및 시스템 파일 설치`를 켠다.

### 3.4 보안 경보 대응

백신 제조사, KISA 보호나라(https://www.boho.or.kr/) 등에서 긴급 업데이트 공지가 나오면 그날 수동 업데이트를 실행하고
3.3의 업데이트 시각으로 확인한다.

### 3.5 증빙 캡처

| OS | 화면 | 캡처 방법 |
| --- | --- | --- |
| Windows | `Windows 보안` → `바이러스 및 위협 방지`(실시간 보호 켬, 보호 업데이트 시각) | `Win + Shift + S` |
| macOS | 선정 제품의 상태 화면(실시간 감시 켬, 업데이트 날짜) | `Cmd + Shift + 4` |

캡처에서 사용자 이름, 이메일, 기기 일련번호는 가린다.

### 3.6 점검 기록

월 1회 점검 결과를 팀 내부 자산 목록에 남긴다.

| 점검일 | PC(내부 식별명) | OS | 실시간 감시 | 마지막 업데이트 | 점검자 |
| --- | --- | --- | --- | --- | --- |
