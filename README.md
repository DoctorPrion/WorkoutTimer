# WorkoutTimer

운동 휴식 타이머 안드로이드 앱. 종목 버튼 누르면 해당 종목 휴식시간으로 바로 시작. 다른 앱 위에 떠 있는 타이머 지원.

## 다운로드

[WorkoutTimer.apk (최신)](https://github.com/DoctorPrion/WorkoutTimer/releases/latest/download/WorkoutTimer.apk)

- main에 push하면 GitHub Actions가 자동 빌드 → Releases `latest`의 APK 교체
- 기존 앱 위에 덮어 설치 가능 (debug 서명)
- 첫 실행 시 "다른 앱 위에 표시" 권한, 알림 권한 허용 필요

## 기능

- 일별(가슴 / 등 / 하체) 종목 버튼 + 워밍업 30초·1분
- 상단 고정 타이머: −15초 / 시작·정지 / +15초
- 휴식 종료 시
  - 위잉위잉 소리 (사인파 흔들림, 서서히 커짐). 진동 없음
  - 음악 안 끊김: 오디오 포커스 요청 안 함, 미디어 볼륨으로 섞여서 재생 (이어폰이면 이어폰으로)
  - 배경만 빨강↔검정 점멸
  - 확인 눌러야만 꺼짐
- 떠 있는 타이머 (앱 밖에 있을 때)
  - 드래그로 위치 자유 이동, 위치 기억
  - 탭하면 −15 / ▶·❚❚ / +15 / 열기 / ✕ 펼침
  - 확인 후에도 같은 종목 휴식시간으로 대기 → ▶ 한 번이면 재시작
  - ✕: 창 닫기 (멈춘 상태면 타이머 종료, 알림도 사라짐)
- 홈 화면 위젯 (기본 2×1, 크기 조절 가능)
  - 남은 시간·종목명 표시, −15 / ▶·❚❚ / +15
  - 휴식 끝나면 빨간 배경 + 확인 버튼
  - 시간·종목명 부분 탭 → 앱 열기. 아직 종목 선택 전이면 ▶도 앱 열기
  - 추가: 홈 화면 길게 누르기 → 위젯 → 휴식 타이머
- 타이머 본체는 포그라운드 서비스에서 동작 → 화면 꺼져도 계속 진행

## 휴식시간

| 휴식 | 종목 |
|---|---|
| 2:30 | 벤치프레스, 로우, 랫풀다운, 레그프레스, 불가리안 스플릿 스쿼트 |
| 2:00 | 데드리프트 (교정 중이라 가볍게) |
| 1:30 | 인클라인, 머신 숄더프레스, 플라이, 레그컬, 레그익스텐션, 어덕터, 어브덕터, 바벨컬, 푸시다운 |
| 1:00 | 사레레, 페이스풀, 오버헤드 익스텐션, 카프레이즈 |
| 0:45 | 바이시클 메뉴버 |
| 0:30~1:00 | 워밍업 세트 |

## 일별 종목

- 가슴: 바이시클 메뉴버, 벤치프레스, 인클라인, 머신 숄더프레스, 플라이, 사레레, 오버헤드 익스텐션, 바이시클 메뉴버
- 등: 데드리프트, 랫풀다운, 로우, 페이스풀, 바벨컬, 푸시다운
- 하체: 레그프레스, 카프레이즈, 불가리안 스플릿 스쿼트, 레그익스텐션, 레그컬, 어덕터, 어브덕터, 사레레

## 구조

```
app/src/main/
├─ assets/index.html          화면 (WebView). 종목 목록·휴식시간은 여기 DAYS / REST 상수
├─ java/.../MainActivity.java WebView + JS 브리지(Android.start/toggle/adjust/ok/state)
├─ java/.../TimerService.java 타이머 상태, 떠 있는 창, 알람 소리
├─ java/.../TimerWidget.java  홈 화면 위젯 (res/layout/widget_timer.xml, res/xml/timer_widget_info.xml)
└─ AndroidManifest.xml        SYSTEM_ALERT_WINDOW, 포그라운드 서비스(specialUse) 권한
.github/workflows/build.yml   빌드 + Releases 업로드
```

- 종목·휴식시간 수정: `assets/index.html`의 `DAYS`, `REST`만 고치면 됨
- 빌드 환경: Java 17, Gradle 8.9, AGP 8.5.2, minSdk 26, targetSdk 34
- 로컬 빌드: Android Studio로 폴더 열고 빌드, 또는 `gradle assembleDebug`
