# 신문 집합소 (Sinmun Jiphapso) — 5대 신문 인기 사설·칼럼

조선일보·중앙일보·동아일보·경향신문·한겨레 다섯 신문의 **5대 카테고리(정치·경제·사회·문화예술·칼럼) 인기 기사 상위 20**을 모아 보여 주고, 카드를 누르면 각 언론사의 **공식 원문 페이지**를 여는 안드로이드 앱과 자동 수집 파이프라인입니다. (v1.2.7 — Google Play Billing `billing-ktx:8.3.0` 업그레이드 · v1.2.6 인앱 결제 `광고 제거`(remove_ads, 1회성 ₩3,900)·구매 복원·배너 즉시 숨김 · 글씨 크기 5단계 1.00×~1.60×(작게·보통·크게·아주 크게·가장 크게), '작게'(0.85×) 삭제·기본값 `보통`(1.15×)·신규 `가장 크게`(1.60×), 헤더 `가+` 버튼 바텀시트 2+2+1 배치·저장 탭 선택 줄 · v1.2.2 인앱 문의하기 화면·전용 문의 페이지(contact.html)·개발자 연락처(psdus0331@gmail.com)·최근 90일 이내 기사만 표시 · 밝고 둥근 카드형 UI · 분야별·신문사별 상위 20 확장(최대 500건) · 하단 배너 광고(Google AdMob) · 블루 레이어 아이콘 · 고정 업로드 서명 키 · v1+v2+v3 서명)

- 웹 랜딩: <https://jootaanim.github.io/opinion-ranking/>
- 목록 JSON: <https://jootaanim.github.io/opinion-ranking/data/opinions.json>
- 개인정보처리방침: <https://jootaanim.github.io/opinion-ranking/privacy-policy.html>

## 원칙 (저작권·Play 정책)

- **기사 본문·요약을 수집·저장·재배포하지 않습니다.** 목록에는 메타데이터(카테고리, 언론사, 유형(사설/칼럼), 제목, 날짜, 순위·순위 유형, 필진, 원문 URL)만 담습니다. JSON에 `body`·`summary` 필드는 없습니다.
- 카드를 누르면 AndroidX **Chrome Custom Tabs**(인앱 브라우저)로 해당 신문사의 공식 원문 페이지를 엽니다. 원문 링크 복사·공유, 북마크 저장, 읽음 표시를 함께 제공합니다.
- 서버비 0원: GitHub Actions가 30분마다 목록을 수집해 GitHub Pages의 정적 JSON(`docs/data/opinions.json`)으로 커밋합니다.
- 개인정보·토큰·API 키를 코드에 넣지 않습니다. 앱은 회원가입이 없고 개인정보를 수집하지 않습니다. `INTERNET` 권한만 사용하며 AdMob 광고는 없습니다.

## 저장소 구조

```
.
├─ app/                         안드로이드 앱 (Kotlin, Material3, ViewBinding 미사용)
│  └─ src/main/
│     ├─ java/com/opinionranking/app/
│     │  ├─ MainActivity.kt      카드형 UI: 헤더·카테고리 탭·신문사 칩·하단 4탭
│     │  ├─ ArticleViews.kt      1위 히어로 카드 · 2~20위 카드(북마크·읽음 배지)
│     │  ├─ Adapters.kt          인기/언론사/언론사 상세/검색·저장 목록 어댑터
│     │  ├─ Opinion.kt           데이터 모델 + JSON 파서(org.json)
│     │  ├─ OpinionRepository.kt GitHub Pages JSON 로드 + SharedPreferences 캐시
│     │  ├─ ReadStore.kt         읽음 표시 저장
│     │  ├─ BookmarkStore.kt     북마크 저장
│     │  ├─ OpinionApp.kt        앱 시작 시 테마 설정 적용 + ThemePrefs
│     │  └─ Ui.kt                dp/색/둥근 배경 등 공통 UI 헬퍼
│     └─ res/                    색(라이트/다크)·벡터 아이콘·런처 아이콘·문자열
├─ scripts/collect.py           5개 언론사 × 5개 카테고리 수집기 → docs/data/opinions.json
├─ docs/                        GitHub Pages (main /docs)
│  ├─ index.html                웹 랜딩
│  ├─ icon-512.png              앱 아이콘 512×512 (Play 스토어 등록용)
│  ├─ privacy-policy.html       개인정보처리방침 (한국어 + English)
│  └─ data/opinions.json        자동 수집 결과
├─ .github/workflows/
│  ├─ collect.yml               30분 주기 수집 + 변경분 커밋
│  └─ android.yml               Debug APK 빌드(기본 디버그 키) + 아티팩트 업로드
├─ requirements.txt
└─ PLAY_STORE_CHECKLIST.md      Play 스토어 출시 준비 목록
```

## 목록 데이터 형식 (`docs/data/opinions.json`)

```json
{
  "updated_at": 1798192658,
  "updated_at_kst": "2026-12-25 20:24",
  "categories": [
    { "key": "politics", "name": "정치" },
    { "key": "economy", "name": "경제" },
    { "key": "society", "name": "사회" },
    { "key": "culture", "name": "문화예술" },
    { "key": "column", "name": "칼럼" }
  ],
  "outlets": [
    { "key": "chosun", "name": "조선일보", "short": "조선", "count": 100,
      "counts": { "politics": 20, "economy": 20, "society": 20, "culture": 20, "column": 20 },
      "updated_at": 1798192658, "status": "ok" }
  ],
  "items": [
    {
      "id": "chosun-3f1a2b4c5d",
      "source": "chosun",
      "source_name": "조선일보",
      "source_short": "조선",
      "category": "column",
      "rank": 1,
      "type": "사설",
      "title": "[사설] …",
      "url": "https://www.chosun.com/opinion/editorial/2026/12/25/…/",
      "author": "",
      "rank_type": "인기",
      "published_date": "2026-12-25"
    }
  ]
}
```

- `rank`: **(신문사 × 카테고리) 안에서의 순위** (1~20).
- `rank_type`: `인기`(공식 인기·많이 본 랭킹) · `주간`(동아일보 주간 보충) · `실시간`(경향신문 실시간 랭킹) · `최신`(공식 랭킹이 20건에 못 미쳐 같은 페이지 최신 목록·공식 섹션 RSS로 보충한 항목). 같은 신문사 안에서도 카테고리마다 20건을 채운 뒤 URL·제목 중복을 제거합니다.
- `type`: `column`(칼럼) 카테고리에서만 `사설`/`칼럼`, 그 외 카테고리는 `기사`.
- `outlets[].status`: `ok`(이번 실행 모두 성공) · `partial`(일부 카테고리 실패, 직전 정상 슬라이스 유지) · `stale`(이번 실행 실패, 직전 정상 데이터 유지) · `error`(보관 중인 데이터 없음).

## 자동 수집 (`scripts/collect.py`)

| 신문사 | 소스 (카테고리별 1페이지) | 수집 규칙 (칸당 최대 20건 = `PER_BUCKET`) |
| --- | --- | --- |
| 조선일보 | `chosun.com/{politics,economy,national,culture-life,opinion}/` + 공식 섹션 RSS 5종(`arc/outboundfeeds/rss/category/…`) | `Fusion.contentCache["chartbeat-toppages"]` 의 `type:"story"` 쿼리(`정치/조선경제/사회/문화/오피니언` 섹션) 인기 10건(`인기`) + 공식 섹션 RSS 최신순에서 중복 제외 보충(`최신`) |
| 중앙일보 | `joongang.co.kr/{politics,money,society,culture,opinion}` | 공식 "많이 본 기사" `ul.rank_list li.card` TOP 5(목록 날짜 사용) + 같은 페이지 최신기사·기사 목록에서 중복 제외 15건 보충 · `인기`/`최신` |
| 동아일보 | `donga.com/news/TrendNews/{daily,weekly}` + 공식 섹션 RSS 5종(`rss.donga.com/…`) | 일간 분야별 5건(`인기`) + 주간 분야별 5건 중복 제외 보충(`주간`) + 공식 섹션 RSS 최신순 보충(`최신`, 기사 주소의 섹션 경로로 분야 확인) |
| 경향신문 | `khan.co.kr/realtime/articles` + 공식 섹션 RSS 5종 | 실시간 TOP 20을 기사 `<meta article:section>`으로 5개 카테고리 분류(`실시간`) + 부족분은 공식 RSS(`politic/economy/society/culture/opinion_news.xml`)로 보충(`최신`). `robots.txt` 금지 경로(`/SecListData.html`, `media.naver.com`)는 사용하지 않음 |
| 한겨레 | `hani.co.kr/arti/{politics,economy,society,culture,opinion}` + 공식 섹션 RSS 5종(`hani.co.kr/rss/…`) | "전체 많이 본 기사" `ArticleAsideMostReadList_wrap` TOP 10(`인기`) + 공식 섹션 RSS 최신순 보충(`최신`) |

- 발행일: URL에 날짜가 있는 기사는 URL/목록에서, 나머지(한겨레, 중앙일보 보충분 등)는 기사 `<meta>`의 발행일만 읽어 채웁니다(본문은 읽지 않음). 직전 JSON에서 같은 URL의 날짜·카테고리를 캐시해 신규 URL만 요청합니다.
- **실패 처리**: 한 신문사·카테고리가 차단·타임아웃·구조 변경으로 실패하면 `::warning::` 로그만 남기고 직전 정상 **해당 슬라이스(신문사×카테고리)** 데이터를 그대로 유지합니다(워크플로는 성공). 다섯 신문사가 모두 실패할 때만 exit 1로 끝나며 기존 파일은 건드리지 않습니다.
- **변경분만 커밋**: 시각 필드를 뺀 내용이 이전과 같으면 파일을 다시 쓰지 않고 커밋도 하지 않습니다.
- 로컬 실행:

```bash
pip install -r requirements.txt
python scripts/collect.py            # 내용이 바뀐 경우에만 저장
python scripts/collect.py --force    # 항상 다시 저장
```

## 안드로이드 앱 (v1.2.7, versionCode 13)

- **광고 제거 인앱 결제(v1.2.6)**: `문의하기 · 앱 정보` 화면 맨 위의 **광고 제거** 카드에서 1회성 비소모성 상품 `remove_ads`(기본 표시가 ₩3,900, Play 연결 시 `formattedPrice` 실시간 사용)를 Google Play Billing(`billing-ktx:8.3.0`, v1.2.7에서 7.1.1 → 8.3.0 업그레이드)으로 구매합니다. **구매 복원** 버튼과 앱 시작·복귀 시 `queryPurchasesAsync(INAPP)` 자동 복원을 지원하며, 승인되지 않은 구매는 `acknowledgePurchase`로 즉시 승인합니다. 구매가 확인되면 하단 배너 슬롯을 즉시 `GONE`으로 숨기고 재로드를 막으며, `SharedPreferences("billing_prefs")` 캐시로 오프라인·재시작 뒤에도 광고를 숨깁니다. 이미 구매했으면 **`광고 제거 완료 ✓`** 배지를 보여 줍니다. Play 스토어가 없는 에뮬레이터·Robolectric에서는 크래시 없이 친절한 안내 문구로 대체합니다. 결제 UI는 `res/values/bools.xml`의 `billing_enabled`(스토어용 `true`, 광고 없는 개인용 빌드는 `false`)로 분리합니다.
- **글씨 크기 조절(v1.2.5)**: 헤더의 `가+` 버튼을 누르면 작은 바텀시트가 열려 **작게(1.00×) · 보통(1.15×, 기본) · 크게(1.30×) · 아주 크게(1.45×) · 가장 크게(1.60×)** 5단계를 미리보기와 함께 즉시 고를 수 있습니다(바텀시트는 2+2+1 배치). v1.2.4의 0.85× '작게' 단계는 없앴고, 저장 키(small/normal/large/xlarge/xxlarge)는 그대로 둔 채 배율을 한 단계씩 키웠습니다. 저장 탭 하단에도 `글씨 크기` 선택 줄이 있습니다. 저장된 값이 없으면 기본값 `보통`(1.15×)로 열리고, 이미 고른 단계가 저장돼 있으면 그대로 유지됩니다. 설정은 `SharedPreferences("ui_prefs")`의 `text_scale`에 저장돼 앱을 껐다 켜도 유지되고, 히어로 카드·기사 카드 제목·메타·배지·카테고리/신문사 칩·언론사 카드·검색 결과 등 본문 글씨에 재시작 없이 바로 반영됩니다. 큰 글씨에서도 잘리지 않도록 카테고리 탭은 자동 축소(AppCompatTextView auto-size), 메타 행은 말줄임, 카테고리 우측 필터와 저장 탭 세그먼트는 가로 스크롤로 두었습니다.
- **문의하기 · 앱 정보 화면(v1.2.2)**: 헤더 오른쪽 정보(ⓘ) 아이콘을 누르면 어느 탭에서나 전용 화면이 열립니다. 운영자 `psdus`(개인 개발자 · 뉴스 애그리게이터 앱, 언론사 아님), 이메일 `psdus0331@gmail.com`(탭하면 메일 앱, `복사` 버튼), 전용 문의 페이지 `https://jootaanim.github.io/opinion-ranking/contact.html`, 앱 소개 웹사이트, 개인정보처리방침, 출처 안내(원본 언론사·필진·원문 링크)를 한 화면에 라벨과 함께 표시합니다. 저장 탭 하단 링크(`문의하기 · 앱 정보 · 개인정보처리방침`)와 목록 푸터에서도 같은 화면이 열립니다.
- **문의하기 · 앱 정보 화면(v1.2.2)**: 헤더 오른쪽 정보(ⓘ) 아이콘을 누르면 어느 탭에서나 전용 화면이 열립니다. 운영자 `psdus`(개인 개발자 · 뉴스 애그리게이터 앱, 언론사 아님), 이메일 `psdus0331@gmail.com`(탭하면 메일 앱, `복사` 버튼), 전용 문의 페이지 `https://jootaanim.github.io/opinion-ranking/contact.html`, 앱 소개 웹사이트, 개인정보처리방침, 출처 안내(원본 언론사·필진·원문 링크)를 한 화면에 라벨과 함께 표시합니다. 저장 탭 하단 링크(`문의하기 · 앱 정보 · 개인정보처리방침`)와 목록 푸터에서도 같은 화면이 열립니다.
- **콘텐츠 신선도(v1.2.2)**: 뉴스 및 잡지 정책(최근 3개월 이내 콘텐츠)에 맞춰 게재일이 90일을 넘긴 기사는 수집기(`scripts/collect.py` `is_fresh`)와 앱 파서(`OpinionParser.isFresh`)에서 걸러 표시하지 않습니다. 날짜가 비어 있는 기사는 거르지 않습니다.
- **전용 문의 웹페이지**: `docs/contact.html` — 제목 `문의하기 · 신문 집합소`, 운영자 `psdus`, 이메일 `psdus0331@gmail.com`(mailto), 뉴스 애그리게이터 설명, 원본 출처 정책, 홈·개인정보처리방침 링크. `docs/index.html` 상단 내비게이션과 `문의하기 (Contact)` 섹션에서도 연결합니다.

- 패키지 `com.opinionranking.app`, `minSdk 26`, `targetSdk 36`, Kotlin, Material 3 (DayNight)
- **밝고 둥근 카드형 UI**: 라이트 배경 `#F2F4F6` / 카드 `#FFFFFF`(20~22dp) / 블루 `#3182F6`, 다크 배경 `#101012` / 카드 `#1C1C21` / 블루 `#4593FC`. 읽은 카드는 `#F7F8FA`+회색 글씨+`✓ 읽음` 칩.
- 상단 헤더: `신문 집합소` 타이틀 + 글씨 크기(`가+`)·검색·문의하기(ⓘ)·다크모드 토글 아이콘 + `• HH:MM 업데이트 · N건` 서브라인.
- 큰 카테고리 탭 5개(`정치 · 경제 · 사회 · 문화예술 · 칼럼`)와 신문사 알약 칩 6개(`전체 · 조선 · 중앙 · 동아 · 경향 · 한겨레`).
- 랭킹 리스트: `{카테고리} · 조회 상위 20` 섹션 헤더, **1위 히어로 카드**(🔥 배지 + 원형 1 + 큰 제목 + → 버튼), **2~20위 카드**(블루 순위 숫자 + 메타 + 제목 + 북마크 토글 + ›). `전체` 선택 시 5개 신문사 1위부터 라운드로빈(1위 5곳 → 2위 5곳 … 20위)으로 섞어 20건을 보여 줍니다. `주간`·`실시간`·`최신` 배지로 공식 랭킹과 보충 항목을 정직하게 구분합니다.
- 하단 플로팅 탭바 4개: **인기**(랭킹) · **언론사**(5개 신문사 카드 → 신문사별 5대 분야 모아보기) · **검색**(전체 기사 실시간 검색, 제목 하이라이트·결과 카운트) · **저장**(북마크 목록 + 읽은 글 필터·읽음 기록 지우기).
- **하단 배너 광고(v1.2.1)**: 하단 탭바 바로 위에 Google AdMob 적응형 배너 슬롯. 상단 1dp 구분선, 로드 전·실패 시 `GONE`(공간을 차지하지 않음), 로드되면 배너 높이만큼 목록 하단 여백을 늘려 마지막 카드가 가려지지 않게 합니다. `MobileAds.initialize`는 `MainActivity`에서 1회, `AdView`는 `onResume`/`onPause`/`onDestroy`에 맞춰 정리합니다. 앱 ID는 `build.gradle.kts`의 `manifestPlaceholders["admobAppId"]`(릴리스 `ca-app-pub-4656291081553950~1540482109` / 디버그 Google 테스트 ID), 배너 단위 ID는 `res/values/strings.xml`(릴리스 `ca-app-pub-4656291081553950/6601237099` / `src/debug/res/values/strings.xml` 테스트 ID).
- 카드 탭 → Chrome Custom Tabs로 공식 원문 열기(자동 읽음 처리), 길게 누르기 → 원문 열기·링크 복사·공유·북마크·읽음 토글.
- 오프라인 캐시(SharedPreferences), 당겨서 새로고침, 정보 대화상자의 개인정보처리방침 링크, 저작권 안내, 다크 모드 수동 토글.
- **앱 아이콘**: `downloads/opinion-ranking-icons/icon_1_blue_layers.png`(512×512)을 원본으로 함. 블루 그라디언트 배경(`ic_launcher_background.xml`) + 카드 심볼 전경(`mipmap-*/ic_launcher_foreground.png`, 108dp 캔버스에서 66dp 안전영역 원 안에 들어가도록 배치)의 적응형 아이콘과, 레거시 `mipmap-*/ic_launcher.png`·`ic_launcher_round.png`(원형 마스크), 테마 아이콘용 `mipmap-*/ic_launcher_monochrome.png`(전경 알파 실루엣)를 함께 둔다.
- **서명 키**: 업로드용 고정 키 `newspaper-hub-upload.jks`(RSA 2048, 10,000일)는 **저장소에 커밋하지 않는다**(`.gitignore`에 `*.jks`·`*.keystore`·`keystore.properties`). `app/build.gradle.kts`는 `RELEASE_SIGNING_PROPERTIES`(properties 파일 경로) 또는 환경 변수 `RELEASE_KEYSTORE_FILE`·`RELEASE_KEYSTORE_PASSWORD`·`RELEASE_KEY_ALIAS`·`RELEASE_KEY_PASSWORD`가 있을 때만 `upload` 서명 설정을 켜고, 없으면 release는 unsigned·debug는 기본 디버그 키로 빌드한다.
- 로컬 빌드(JDK 17, Android SDK 필요):

```bash
./gradlew assembleDebug
# 결과: app/build/outputs/apk/debug/app-debug.apk

# 고정 업로드 키로 서명한 릴리스 빌드 (키 파일·비밀번호는 저장소 밖에 둔다)
RELEASE_SIGNING_PROPERTIES=/path/to/keystore.properties ./gradlew assembleRelease
# 결과: app/build/outputs/apk/release/app-release.apk
```

- CI 빌드: GitHub Actions → **android** 워크플로(푸시 시 자동 또는 `workflow_dispatch`)가 APK를 빌드하고 `aapt2 dump badging`으로 패키지·버전을 검증한 뒤 `opinion-ranking-debug-apk` 아티팩트로 올립니다. 받기:

```bash
gh run download -R jootaanim/opinion-ranking -n opinion-ranking-debug-apk
```

## 라이선스·출처

- 기사 제목·원문 주소·필진 등 모든 기사 정보는 각 언론사에 귀속됩니다. 본 앱은 각 언론사의 공식 페이지로 연결할 뿐입니다.
- 파싱 규칙은 `work/opinion-ranking-probe/ranking-matrix.md`(조사·검증 기록)의 결과를 따릅니다.
