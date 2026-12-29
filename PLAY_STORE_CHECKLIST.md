# Google Play 스토어 출시 준비 목록 — 신문 집합소 (`com.opinionranking.app`)

현재 저장소의 CI(`android.yml`)는 **Debug APK**(기본 디버그 키 서명)를 빌드하고, 로컬에서는 고정 업로드 키 `newspaper-hub-upload.jks`로 서명한 **Release APK**(`v1.2.7`, versionCode 13)를 빌드합니다. 키 파일과 비밀번호는 저장소 밖(`downloads/opinion-ranking-keystore/`)에만 둡니다.
Play 스토어에 올리려면 아래 순서로 진행합니다.

## 이미 준비된 것

- [x] 앱 패키지 ID `com.opinionranking.app` — 한 번 업로드하면 변경 불가
- [x] `versionCode 13` / `versionName 1.2.7` (v1.2.7: Google Play Billing `7.1.1` → `8.3.0` 업그레이드 — Play Console 8.0.0 이상 요구 대응, `QueryProductDetailsResult`·`oneTimePurchaseOfferDetailsList`·offerToken·`enableAutoServiceReconnection()`, 기능 변화 없음; v1.2.6: 인앱 결제 `광고 제거` `remove_ads` — 1회성 영구, 기본 표시가 ₩3,900, 구매 복원, 구매 즉시 배너 숨김·재로드 차단, `광고 제거 완료 ✓` 배지; v1.2.5: 글씨 크기 5단계 1.00×~1.60× — 0.85× '작게' 삭제, 기본값 `보통`(1.15×), `가장 크게`(1.60×) 추가, 헤더 `가+` 버튼; v1.2.4: 글씨 크기 5단계 확장 — 기본값 `크게`(1.15×), `가장 크게`(1.45×) 추가, 바텀시트 2+2+1 배치; v1.2.3: 글씨 크기 조절 — 헤더 `가` 버튼 바텀시트·저장 탭 선택 줄·SharedPreferences 저장; v1.2.2: 인앱 문의하기 화면·전용 문의 페이지 `https://jootaanim.github.io/opinion-ranking/contact.html`·90일 이내 기사만 표시)
- [x] 앱 이름 `신문 집합소`
- [x] 런처 아이콘: 블루 레이어(적응형 배경 그라디언트 + 카드 전경 + 모노크롬 레이어, 레거시 원형·정사각 PNG), 스토어용 `docs/icon-512.png`
- [x] 업로드 서명 키 `newspaper-hub-upload.jks`(RSA 2048, 10,000일) 생성·`downloads/opinion-ranking-keystore/`에 보관(저장소 미포함). 업로드 인증서: `upload_certificate.pem`
  - 인증서 SHA-256: `EB:97:DD:35:E0:2F:0B:27:AC:A0:D5:C4:BB:9B:9C:B8:AE:37:81:FE:76:39:5C:43:E1:C4:E9:37:10:C4:DC:B4`
- [x] 개인정보처리방침 공개 URL: <https://jootaanim.github.io/opinion-ranking/privacy-policy.html>
- [x] 전용 문의 페이지(뉴스 및 잡지 선언 연락처 정보 URL): <https://jootaanim.github.io/opinion-ranking/contact.html> — 운영자 psdus · 이메일 psdus0331@gmail.com
- [x] 앱 소개 웹 랜딩: <https://jootaanim.github.io/opinion-ranking/>
- [x] **하단 배너 광고(Google AdMob) — v1.2.1부터**: 앱 ID `ca-app-pub-4656291081553950~1540482109`, 배너 단위 `banner_main` `ca-app-pub-4656291081553950/6601237099`. 디버그 빌드는 Google 공식 테스트 ID 사용
- [x] 계정·로그인 없음, 개발자의 개인정보 수집 없음(광고는 Google AdMob이 자체 정책에 따라 처리 — 개인정보처리방침 3항)
- [x] 권한: `INTERNET`, `ACCESS_NETWORK_STATE`, `com.google.android.gms.permission.AD_ID`(AdMob SDK가 매니페스트에 합침: `ACCESS_ADSERVICES_AD_ID` 등)
- [x] 기사 본문 미수집 — 목록은 메타데이터만, 본문은 각 언론사 공식 페이지(Custom Tabs)로 연결

## 남은 일 (출시 순서)

### 1. 릴리스 서명 키 (고정 업로드 키 — 생성 완료)

키 파일과 비밀번호는 저장소에 올리지 않습니다(공개 저장소!). `newspaper-hub-upload.jks`(alias `newspaper-hub-upload`, RSA 2048, 10,000일)는 `downloads/opinion-ranking-keystore/`에만 보관합니다.

- [x] `newspaper-hub-upload.jks` 생성 후 저장소 밖에 보관(분실하면 앱 업데이트 불가 — 반드시 백업)
- [x] `keystore.properties`(로컬 전용, `.gitignore`에 추가) 작성 — `KEYSTORE_FILE`·`KEY_ALIAS`·`KEYSTORE_PASSWORD`·`KEY_PASSWORD`
- [x] `app/build.gradle.kts`의 `signingConfigs.upload` 연결: `RELEASE_SIGNING_PROPERTIES=/path/to/keystore.properties ./gradlew assembleRelease` (환경 변수 `RELEASE_KEYSTORE_FILE`·`RELEASE_KEYSTORE_PASSWORD`·`RELEASE_KEY_ALIAS`·`RELEASE_KEY_PASSWORD`도 지원)
- [ ] (선택) GitHub Actions에서도 고정 키로 서명하려면 저장소 Settings → Secrets에 `RELEASE_KEYSTORE_BASE64`·`RELEASE_KEYSTORE_PASSWORD`·`RELEASE_KEY_ALIAS`·`RELEASE_KEY_PASSWORD`를 등록하고 `android.yml`에서 복원·주입 (현재 GitHub App 연결에는 Secrets 권한이 없어 로컬 서명으로 배포)

### 2. AAB(App Bundle) 빌드

- [x] `app/build.gradle.kts`의 release 빌드에 서명 설정 적용(키가 주입될 때만)
- [ ] 빌드:

```bash
./gradlew bundleRelease
# 결과: app/build/outputs/bundle/release/app-release.aab
```

- [ ] (선택) `android.yml`에 `bundleRelease` 잡을 추가해 GitHub Actions 아티팩트로 받기
- [ ] 버전 올릴 때마다 `versionCode` +1, `versionName` 갱신
- [ ] Play Console 업로드 전에 `bundletool` 또는 Play Console 내부 테스트 트랙으로 설치 확인

### 3. 스토어 등록 자산 준비

- [x] 앱 아이콘 PNG 512×512 — `docs/icon-512.png`
- [ ] 기능 그래픽 PNG 1024×500 (선택이지만 권장)
- [ ] 휴대폰 스크린샷 최소 2장(권장 4~8장): 목록 화면·필터·검색·읽음 표시·다크 모드
- [ ] 짧은 설명(80자 이내) 예: "조선·중앙·동아·경향·한겨레의 인기 사설과 칼럼을 한 곳에서"
- [ ] 자세한 설명(4000자 이내)
- [ ] 앱 제목: `신문 집합소` (30자 이내)

### 4. Play Console 새 앱 등록

- [ ] Play Console → **앱 만들기** (계정: `psdus` / `psdus0331@gmail.com`)
  - 앱 이름 `신문 집합소`, 기본 언어 한국어, 앱(게임 아님), 무료
- [ ] **앱 액세스**: 로그인 없음 → "모든 기능이 제한 없이 제공됩니다"
- [ ] **광고**: "예, 앱에 광고가 있습니다" (v1.2.1부터 Google AdMob 하단 배너 — v1.2.0 제출은 "아니요"였음)
- [ ] **콘텐츠 등급**: 설문 작성 (뉴스·정보성, 사용자 제작 콘텐츠 없음)
- [ ] **타깃층**: 만 13세 이상(또는 18세 이상) — 아동 대상 아님
- [ ] **데이터 안전(Data safety)** — v1.2.0 제출의 "수집 없음"을 v1.2.1부터 아래로 변경:
  - 수집·공유: **기기 또는 기타 ID**(광고 ID), **대략적 위치**(IP 기반), **앱 상호작용**, **진단** — 목적: 광고·마케팅, 분석, 사기 예방·보안·규정 준수
  - 암호화: 예 / 데이터 삭제 요청: 앱 삭제 시 기기 내 데이터 삭제 / 계정 생성 없음
- [ ] **광고 ID**: "예" — AdMob SDK가 광고 ID를 사용(목적: 광고·마케팅, 분석, 사기 예방·보안)
- [ ] **개인정보처리방침 URL**: `https://jootaanim.github.io/opinion-ranking/privacy-policy.html`
- [ ] **뉴스 앱 정책**: 뉴스·시사 콘텐츠는 표시만 하고 원문 언론사로 연결함을 설명. 필요 시 "뉴스 앱" 선언에서 이 앱은 단순 링크 모음(집계)임을 명시
- [ ] **내부 테스트 트랙**으로 먼저 배포 → 본인 휴대폰에서 설치·실행 확인 후 **프로덕션** 제출
- [ ] (선택) 국가: 대한민국 우선 출시

### 5. AdMob 연결 (v1.2.1에서 완료)

- [x] AdMob 계정(`pub-4656291081553950`)에 앱 `신문 집합소` 등록 — 앱 ID `ca-app-pub-4656291081553950~1540482109`
- [x] 배너 광고 단위 `banner_main` 생성 — `ca-app-pub-4656291081553950/6601237099`
- [x] `play-services-ads:24.9.0` 의존성·하단 배너(하단 탭 바로 위) 추가, 디버그는 Google 테스트 ID / 릴리스는 실제 ID
- [x] `app-ads.txt`는 이미 `https://jootaanim.github.io/app-ads.txt`에 게시되어 있음(Play Console 스토어 등록정보의 웹사이트를 `https://jootaanim.github.io/`로 설정 필요)
- [x] 개인정보처리방침에 AdMob·광고 식별자 항목 추가
- [ ] Play Console 데이터 안전 양식에 광고 ID·데이터 항목(인앱 결제 포함) 반영 후 새 버전(`versionCode 13`/`1.2.7`)으로 업데이트 제출
- [ ] Play Console → 수익 창출 → 인앱 상품에 **`remove_ads`**(1회성, ₩3,900) 상품 생성·활성화(결제 프로필·정산 계좌·세무 정보 등록 후 가능)

## 참고

- 언론사 페이지 구조가 바뀌면 `scripts/collect.py`의 해당 파서만 고치면 됩니다. 수집 실패 시 직전 데이터가 유지되고 `docs/data/opinions.json`의 `outlets[].status`가 `stale`로 표시됩니다.
- 기사 본문을 앱에 넣거나 서버에서 긁어 재배포하지 마세요(저작권·Play 정책 위반).
