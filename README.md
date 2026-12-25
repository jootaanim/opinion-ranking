# 5대 사설·칼럼 (Korea 5 Opinions)

조선일보·중앙일보·동아일보·경향신문·한겨레 다섯 신문의 **인기 사설·칼럼 목록**을 모아 보여 주고, 카드를 누르면 각 언론사의 **공식 원문 페이지**를 여는 안드로이드 앱과 자동 수집 파이프라인입니다.

- 웹 랜딩: <https://jootaanim.github.io/opinion-ranking/>
- 목록 JSON: <https://jootaanim.github.io/opinion-ranking/data/opinions.json>
- 개인정보처리방침: <https://jootaanim.github.io/opinion-ranking/privacy-policy.html>

## 원칙 (저작권·Play 정책)

- **기사 본문을 수집·저장·재배포하지 않습니다.** 목록에는 메타데이터(언론사, 유형(사설/칼럼), 제목, 날짜, 인기 순위, 필진, 원문 URL)만 담습니다. JSON에 `body`·`summary` 필드는 없습니다.
- 카드를 누르면 AndroidX **Chrome Custom Tabs**(인앱 브라우저)로 해당 신문사의 공식 원문 페이지를 엽니다. 원문 링크 복사·공유 버튼을 함께 제공합니다.
- 서버비 0원: GitHub Actions가 30분마다 목록을 수집해 GitHub Pages의 정적 JSON(`docs/data/opinions.json`)으로 커밋합니다.
- 개인정보·토큰·API 키를 코드에 넣지 않습니다. 앱은 회원가입이 없고 개인정보를 수집하지 않습니다.
- **AdMob 광고는 이번 버전(1.0.0)에 넣지 않았습니다.** Play 스토어 앱 등록 후 연결 예정입니다.

## 저장소 구조

```
.
├─ app/                         안드로이드 앱 (Kotlin, ViewBinding, Material3)
│  └─ src/main/
│     ├─ java/com/opinionranking/app/
│     │  ├─ MainActivity.kt      필터 칩·검색·목록·Custom Tabs·정보 시트
│     │  ├─ OpinionAdapter.kt    기사 카드(배지·제목·읽음 표시·링크 메뉴)
│     │  ├─ Opinion.kt           데이터 모델 + JSON 파서(org.json)
│     │  ├─ OpinionRepository.kt GitHub Pages JSON 로드 + SharedPreferences 캐시
│     │  └─ ReadStore.kt         읽음 표시 저장
│     └─ res/                    레이아웃·색(라이트/다크)·벡터 아이콘·적응형 런처 아이콘
├─ scripts/collect.py           5개 언론사 파서(미니앱 파서 이식) → docs/data/opinions.json
├─ docs/                        GitHub Pages (main /docs)
│  ├─ index.html                웹 랜딩
│  ├─ privacy-policy.html       개인정보처리방침 (한국어 + English)
│  └─ data/opinions.json        자동 수집 결과
├─ .github/workflows/
│  ├─ collect.yml               30분 주기 수집 + 변경분 커밋
│  └─ android.yml               Debug APK 빌드 + 아티팩트 업로드
├─ requirements.txt
└─ PLAY_STORE_CHECKLIST.md      Play 스토어 출시 준비 목록
```

## 목록 데이터 형식 (`docs/data/opinions.json`)

```json
{
  "updated_at": 1798192658,
  "updated_at_kst": "2026-12-25 18:57",
  "outlets": [
    { "key": "chosun", "name": "조선일보", "short": "조선", "count": 7, "updated_at": 1798192658, "status": "ok" }
  ],
  "items": [
    {
      "id": "chosun-3f1a2b4c5d",
      "source": "chosun",
      "source_name": "조선일보",
      "source_short": "조선",
      "rank": 1,
      "type": "사설",
      "title": "[사설] …",
      "url": "https://www.chosun.com/opinion/editorial/2026/12/25/…/",
      "author": "",
      "rank_type": "",
      "published_date": "2026-12-25"
    }
  ]
}
```

- `outlets[].status`: `ok`(이번 실행 성공) · `stale`(이번 실행 실패, 직전 정상 데이터 유지) · `error`(보관 중인 데이터 없음)
- `rank`: 언론사별 인기 순위. 앱은 **최신 날짜 우선 → 인기 순위 오름차순**으로 정렬합니다.

## 자동 수집 (`scripts/collect.py`)

- 언론사별 수집처
  - 조선일보: `https://www.chosun.com/opinion/` (Fusion `chartbeat-toppages` 오피니언 섹션, 최대 7건)
  - 중앙일보: `https://www.joongang.co.kr/opinion` ("오피니언 많이 본 기사", 최대 5건)
  - 동아일보: `https://www.donga.com/news/Opinion` ("최근 인기 사설·칼럼", 최대 5건)
  - 경향신문: `https://www.khan.co.kr/realtime/articles` + `https://www.khan.co.kr/opinion` (최대 7건)
  - 한겨레: `https://www.hani.co.kr/arti/opinion` ("오피니언 전체 많이 본 기사", 최대 10건)
- 발행일이 URL에 없는 기사(중앙일보·한겨레)는 기사 페이지의 `<meta>` 발행일만 읽어 채웁니다(본문은 읽지 않음).
- **실패 처리**: 한 언론사가 차단·타임아웃·구조 변경으로 실패하면 `::warning::` 로그만 남기고 직전 정상 데이터를 유지합니다(워크플로는 성공, 실패 메일 없음). 다섯 곳이 모두 실패할 때만 실패로 끝나며 기존 파일은 건드리지 않습니다.
- **변경분만 커밋**: 시각 필드를 뺀 내용이 이전과 같으면 파일을 다시 쓰지 않고 커밋도 하지 않습니다.
- 로컬 실행:

```bash
pip install -r requirements.txt
python scripts/collect.py            # 내용이 바뀐 경우에만 저장
python scripts/collect.py --force    # 항상 다시 저장
```

## 안드로이드 앱

- 패키지 `com.opinionranking.app`, `minSdk 26`, `targetSdk 36`, Kotlin, ViewBinding, Material 3 (DayNight)
- 기능: JSON 비동기 로드 + 로컬 캐시 + 당겨서 새로고침, 언론사·유형 필터 칩, 검색(제목·필진·언론사), 기사 카드(언론사 컬러 배지 · 인기 N위 배지 · 사설/칼럼 태그 · 날짜 · 18sp 제목 · 필진 · 읽음 표시), Chrome Custom Tabs, 원문 링크 복사·공유, 다크 모드, 에지 투 에지 인셋, 정보 시트의 개인정보처리방침 링크, 하단 저작권 안내 문구
- 로컬 빌드(JDK 17, Android SDK 필요):

```bash
./gradlew assembleDebug
# 결과: app/build/outputs/apk/debug/app-debug.apk
```

- CI에서 빌드: GitHub Actions → **android** 워크플로를 수동 실행(`workflow_dispatch`)하면 아티팩트 `opinion-ranking-debug-apk`로 `app-debug.apk`가 올라옵니다. 받기:

```bash
gh run download -R jootaanim/opinion-ranking -n opinion-ranking-debug-apk
```

## 라이선스·출처

- 기사 제목·원문 주소·필진 등 모든 기사 정보는 각 언론사에 귀속됩니다. 본 앱은 각 언론사의 공식 페이지로 연결할 뿐입니다.
- 파싱 규칙은 환진 님의 미니앱 `5대 신문 인기 사설·칼럼`(`mini-apps/opinion-ranking/app.py`)에서 이식했습니다.
