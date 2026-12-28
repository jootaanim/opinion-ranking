#!/usr/bin/env python3
"""5대 신문(조선일보·중앙일보·동아일보·경향신문·한겨레) 5대 카테고리(정치·경제·사회·문화예술·칼럼)
인기 기사 메타데이터 수집기 — (신문사 × 카테고리)마다 최대 20건(공식 랭킹 + 정직한 보완).

- 기사 본문·요약은 절대 수집·저장하지 않는다. 제목·유형(사설/칼럼)·필진·날짜·인기 순위·
  원문 URL 같은 메타데이터만 모아 docs/data/opinions.json 에 쓴다.
- 한 신문사·카테고리가 일시적으로 실패(차단·타임아웃·구조 변경)하면 ::warning:: 로그만 남기고
  직전 정상 해당 슬라이스(신문사×카테고리) 데이터를 그대로 유지한다(exit 0).
  다섯 신문사가 모두 실패할 때만 exit 1.
- 소스 규칙은 work/opinion-ranking-probe/ranking-matrix.md 의 검증 결과를 따른다.
"""

import argparse
import datetime
import email.utils
import hashlib
import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor, as_completed
from html import unescape as html_unescape
from html.parser import HTMLParser
from urllib.parse import urljoin, urlsplit, urlunsplit

import requests

try:
    from zoneinfo import ZoneInfo

    KST = ZoneInfo("Asia/Seoul")
except Exception:  # pragma: no cover
    KST = datetime.timezone(datetime.timedelta(hours=9))

TIMEOUT = 12

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/124.0 Safari/537.36"
)
HEADERS = {
    "User-Agent": UA,
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "ko-KR,ko;q=0.9,en;q=0.8",
}

DEFAULT_OUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "docs", "data", "opinions.json",
)

# 5대 카테고리 (표시 순서 = 앱 탭 순서)
CATEGORIES = [
    ("politics", "정치"),
    ("economy", "경제"),
    ("society", "사회"),
    ("culture", "문화예술"),
    ("column", "칼럼"),
]
CAT_KEYS = [k for k, _ in CATEGORIES]
CAT_NAMES = dict(CATEGORIES)

# (신문사 × 카테고리) 한 칸에 담는 최대 건수 — 앱의 '조회 상위 20'과 같은 값.
PER_BUCKET = 20

# 같은 실행 안에서 반복 조회를 피하는 캐시 (이전 JSON에서 채운다)
DATE_CACHE = {}   # url -> YYYY-MM-DD
CAT_CACHE = {}    # khan article url -> category key


# ---------------------------------------------------------------------------
# helpers
# ---------------------------------------------------------------------------

def clean(text):
    return re.sub(r"\s+", " ", text or "").strip()


def clip(text, n):
    text = clean(text)
    if len(text) > n:
        return text[: n - 1].rstrip() + "…"
    return text


def canon_url(base, href):
    if not href:
        return ""
    href = href.strip()
    if href.startswith("//"):
        href = "https:" + href
    url = urljoin(base, href)
    p = urlsplit(url)
    if p.scheme not in ("http", "https"):
        return ""
    return urlunsplit((p.scheme, p.netloc, p.path, "", ""))


def make_item(source, category, title, url, typ, author="", rank_type="", published_date=""):
    """목록에 담는 최소 메타데이터. (본문·요약 없음)"""
    title = clean(title)
    url = (url or "").strip()
    if not title or not url.startswith("http"):
        return None
    if typ not in ("사설", "칼럼"):
        typ = "칼럼"
    digest = hashlib.sha1(url.encode("utf-8")).hexdigest()[:10]
    pub = (published_date or "").strip()[:10]
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", pub):
        pub = DATE_CACHE.get(url, "")
    return {
        "id": f"{source}-{digest}",
        "category": category,
        "type": typ,
        "title": clip(title, 220),
        "url": url,
        "author": clip(author, 60),
        "rank_type": clip(rank_type, 20),
        "published_date": pub,
    }


MAX_AGE_DAYS = 90


def is_fresh(published_date, now_epoch):
    """게재일이 최근 90일(3개월) 이내인지. 날짜가 없거나 해석할 수 없으면 거르지 않는다.
    뉴스 및 잡지 정책(최근 3개월 이내 콘텐츠)에 맞춰 오래된 인기·추천 기사가 섞이지 않게 한다."""
    s = (published_date or "").strip()[:10]
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", s):
        return True
    try:
        d = datetime.datetime.strptime(s, "%Y-%m-%d").date()
    except ValueError:
        return True
    today = datetime.datetime.fromtimestamp(now_epoch, KST).date()
    return (today - d).days <= MAX_AGE_DAYS


def get_html(url, timeout=TIMEOUT):
    last = None
    for attempt in range(2):
        try:
            r = requests.get(url, headers=HEADERS, timeout=timeout)
            r.raise_for_status()
            ctype = (r.headers.get("Content-Type") or "").lower()
            if "charset" not in ctype or "utf-8" not in ctype:
                r.encoding = "utf-8"
            return r.text
        except Exception as e:  # noqa: BLE001
            last = e
            if attempt == 0:
                time.sleep(1.0)
    raise last


# ---------------------------------------------------------------------------
# 날짜 변환
# ---------------------------------------------------------------------------

def iso_to_kst_date(value):
    s = (value or "").strip()
    if not s:
        return ""
    if s.endswith("Z") or s.endswith("z"):
        s = s[:-1] + "+00:00"
    try:
        dt = datetime.datetime.fromisoformat(s)
    except Exception:
        m = re.match(r"^(\d{4})-(\d{2})-(\d{2})", s)
        return valid_date8(m.group(1) + m.group(2) + m.group(3)) if m else ""
    if dt.tzinfo is not None:
        dt = dt.astimezone(KST)
    return dt.strftime("%Y-%m-%d")


def valid_date8(s):
    if not re.fullmatch(r"\d{8}", s or ""):
        return ""
    try:
        d = datetime.datetime.strptime(s, "%Y%m%d")
    except Exception:
        return ""
    if not (2000 <= d.year <= 2100):
        return ""
    return d.strftime("%Y-%m-%d")


def dot_date_to_iso(value):
    # "2026.12.25 13:10" -> "2026-12-25"
    m = re.match(r"^\s*(\d{4})\.(\d{2})\.(\d{2})", value or "")
    if not m:
        return ""
    return valid_date8(m.group(1) + m.group(2) + m.group(3))


def chosun_url_date(url):
    m = re.search(r"/(\d{4})/(\d{2})/(\d{2})/", urlsplit(url).path)
    return valid_date8(m.group(1) + m.group(2) + m.group(3)) if m else ""


def donga_url_date(url):
    # /news/Opinion/article/all/20261220/135234779/2
    m = re.search(r"/article/(?:[^/]+/)?(\d{8})(?:/|$)", urlsplit(url).path)
    return valid_date8(m.group(1)) if m else ""


def khan_url_date(url):
    # /article/202612211050001
    m = re.search(r"/article/(\d{8})\d+", urlsplit(url).path)
    return valid_date8(m.group(1)) if m else ""


def rfc822_to_kst_date(value):
    try:
        dt = email.utils.parsedate_to_datetime((value or "").strip())
        if dt is not None:
            if dt.tzinfo is not None:
                dt = dt.astimezone(KST)
            return dt.strftime("%Y-%m-%d")
    except Exception:
        pass
    m = re.search(r"(\d{1,2})\s+([A-Za-z]{3})\s+(\d{4})", value or "")
    if m:
        try:
            d = datetime.datetime.strptime(
                f"{m.group(1)} {m.group(2)} {m.group(3)}", "%d %b %Y"
            )
            return d.strftime("%Y-%m-%d")
        except Exception:
            pass
    return ""


def extract_meta_date(html):
    """기사 페이지 <meta>의 발행일만 읽는다. 본문은 읽지 않는다."""
    for attr in ("article:published_time", "pubdate", "datePublished"):
        pat_a = re.escape(attr)
        m = re.search(
            r'<meta[^>]+(?:property|name|itemprop)\s*=\s*["\']' + pat_a +
            r'["\'][^>]*?content\s*=\s*["\']([^"\']+)["\']',
            html, re.I,
        )
        if not m:
            m = re.search(
                r'<meta[^>]+content\s*=\s*["\']([^"\']+)["\'][^>]*?(?:property|name|itemprop)\s*=\s*["\']' + pat_a +
                r'["\']',
                html, re.I,
            )
        if m:
            d = iso_to_kst_date(html_unescape(m.group(1)).strip())
            if d:
                return d
    m = re.search(r'"datePublished"\s*:\s*"([^"]+)"', html)
    if m:
        return iso_to_kst_date(html_unescape(m.group(1)))
    return ""


def extract_meta_section(html):
    """기사 페이지 <meta property="article:section"> 값만 읽는다. 본문은 읽지 않는다."""
    m = re.search(
        r'<meta[^>]+(?:property|name)\s*=\s*["\']article:section["\'][^>]*?content\s*=\s*["\']([^"\']+)["\']',
        html, re.I,
    )
    if not m:
        m = re.search(
            r'<meta[^>]+content\s*=\s*["\']([^"\']+)["\'][^>]*?(?:property|name)\s*=\s*["\']article:section["\']',
            html, re.I,
        )
    return clean(html_unescape(m.group(1))) if m else ""


def attach_meta_dates(items, timeout=5):
    """목록에 날짜가 없는 기사의 발행일만 기사 페이지 메타에서 채운다(본문 미수집).
    이미 아는 URL은 DATE_CACHE를 재사용해 신규 URL만 요청한다."""
    if not items:
        return items
    missing = []
    seen_missing = set()
    for it in items:
        if not isinstance(it, dict):
            continue
        u = it.get("url") or ""
        if not u:
            continue
        if it.get("published_date"):
            DATE_CACHE.setdefault(u, it["published_date"])
            continue
        cached = DATE_CACHE.get(u, "")
        if cached:
            it["published_date"] = cached
            continue
        if u not in seen_missing:
            seen_missing.add(u)
            missing.append(u)
    if not missing:
        return items

    def fetch_date(u):
        try:
            return extract_meta_date(get_html(u, timeout=timeout))
        except Exception:
            return ""

    found = {}
    try:
        with ThreadPoolExecutor(max_workers=min(6, len(missing))) as ex:
            futs = {ex.submit(fetch_date, u): u for u in missing}
            for f in as_completed(futs):
                u = futs[f]
                try:
                    d = f.result()
                except Exception:
                    d = ""
                if d:
                    found[u] = d
                    DATE_CACHE[u] = d
    except Exception:
        pass
    for it in items:
        if isinstance(it, dict) and not it.get("published_date"):
            it["published_date"] = found.get(it.get("url") or "", "") or ""
    return items


def title_key(title):
    """제목 중복 판정용 키 — 공백·문장부호·따옴표를 뺀 소문자 제목."""
    t = re.sub(r"[\s\"'“”‘’·…\.,!?\-–—\[\]()<>《》|/]", "", (title or "").lower())
    return t[:120]


def seen_from(items):
    """이미 담은 항목의 URL·제목 키를 dedupe_add 용 seen 집합으로 만든다."""
    out = set()
    for it in items:
        if not isinstance(it, dict):
            continue
        u = it.get("url") or ""
        if u:
            out.add(u)
        tk = title_key(it.get("title") or "")
        if tk:
            out.add("t:" + tk)
    return out


def dedupe_add(items, seen, item, limit=None):
    """URL 또는 제목(정규화)이 이미 있으면 건너뛰고 담는다."""
    if not item:
        return
    if limit is not None and len(items) >= limit:
        return
    url = item["url"]
    tk = "t:" + title_key(item["title"])
    if url in seen or tk in seen:
        return
    seen.add(url)
    seen.add(tk)
    items.append(item)


# ---------------------------------------------------------------------------
# Lightweight DOM built on the standard library
# ---------------------------------------------------------------------------

VOID_TAGS = {
    "area", "base", "br", "col", "embed", "hr", "img", "input", "link",
    "meta", "param", "source", "track", "wbr",
}


class Node:
    __slots__ = ("tag", "attrs", "children", "parent")

    def __init__(self, tag, attrs=None, parent=None):
        self.tag = tag
        self.attrs = attrs or {}
        self.children = []
        self.parent = parent

    def classes(self):
        return (self.attrs.get("class") or "").split()

    def get(self, name, default=""):
        v = self.attrs.get(name)
        return default if v is None else v

    def text(self):
        out = []
        stack = [self]
        while stack:
            n = stack.pop()
            if isinstance(n, str):
                out.append(n)
                continue
            out.append(" ")
            stack.extend(reversed(n.children))
        return clean("".join(out))


class DomBuilder(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.root = Node("root")
        self.stack = [self.root]

    def handle_starttag(self, tag, attrs):
        node = Node(tag, dict(attrs), self.stack[-1])
        self.stack[-1].children.append(node)
        if tag not in VOID_TAGS:
            self.stack.append(node)

    def handle_startendtag(self, tag, attrs):
        node = Node(tag, dict(attrs), self.stack[-1])
        self.stack[-1].children.append(node)

    def handle_endtag(self, tag):
        for i in range(len(self.stack) - 1, 0, -1):
            if self.stack[i].tag == tag:
                del self.stack[i:]
                break

    def handle_data(self, data):
        if data:
            self.stack[-1].children.append(data)


def parse_dom(html):
    b = DomBuilder()
    try:
        b.feed(html or "")
        b.close()
    except Exception:
        pass
    return b.root


def has_class(node, part):
    return any(part in c for c in node.classes())


def iter_desc(node, tags=None, cls_has=None):
    for c in node.children:
        if isinstance(c, Node):
            if (tags is None or c.tag in tags) and (cls_has is None or has_class(c, cls_has)):
                yield c
            yield from iter_desc(c, tags, cls_has)


def first_desc(node, tags=None, cls_has=None):
    for d in iter_desc(node, tags, cls_has):
        return d
    return None


def find_ancestor(node, tags=None, cls_has=None):
    cur = node.parent
    while cur is not None:
        if (tags is None or cur.tag in tags) and (cls_has is None or has_class(cur, cls_has)):
            return cur
        cur = cur.parent
    return None


def collect_links(node, href_part):
    out = []
    for a in iter_desc(node, tags={"a"}):
        if href_part in a.get("href"):
            out.append(a)
    return out


def parallel_get(urls, timeout=TIMEOUT, max_workers=6):
    """URL 목록을 병렬로 받아 {url: text or None}로 돌려준다."""
    out = {u: None for u in urls}
    if not urls:
        return out

    def one(u):
        try:
            return get_html(u, timeout=timeout)
        except Exception:
            return None

    with ThreadPoolExecutor(max_workers=min(max_workers, len(urls))) as ex:
        futs = {ex.submit(one, u): u for u in urls}
        for f in as_completed(futs):
            u = futs[f]
            try:
                out[u] = f.result()
            except Exception:
                out[u] = None
    return out


def opinion_type(title, url, editorial_markers=("/editorial/",)):
    path = urlsplit(url).path
    if any(m in path for m in editorial_markers) or title.strip().startswith("[사설]"):
        return "사설"
    return "칼럼"


# ---------------------------------------------------------------------------
# 조선일보 — Fusion.contentCache["chartbeat-toppages"] (type:"story", limit:10) 인기 10건
#            + 공식 섹션 RSS 최신순 보완("최신")으로 20건
# ---------------------------------------------------------------------------

CHOSUN_PAGES = [
    ("politics", "https://www.chosun.com/politics/", "정치"),
    ("economy", "https://www.chosun.com/economy/", "조선경제"),
    ("society", "https://www.chosun.com/national/", "사회"),
    ("culture", "https://www.chosun.com/culture-life/", "문화"),
    ("column", "https://www.chosun.com/opinion/", "오피니언"),
]

CHOSUN_RSS = [
    ("politics", "https://www.chosun.com/arc/outboundfeeds/rss/category/politics/?outputType=xml"),
    ("economy", "https://www.chosun.com/arc/outboundfeeds/rss/category/economy/?outputType=xml"),
    ("society", "https://www.chosun.com/arc/outboundfeeds/rss/category/national/?outputType=xml"),
    ("culture", "https://www.chosun.com/arc/outboundfeeds/rss/category/culture-life/?outputType=xml"),
    ("column", "https://www.chosun.com/arc/outboundfeeds/rss/category/opinion/?outputType=xml"),
]


def parse_chosun_category(html, category, section_name):
    items, seen = [], set()
    marker = "Fusion.contentCache="
    pos = html.find(marker)
    if pos < 0:
        raise ValueError("Fusion.contentCache 없음")
    brace = html.find("{", pos + len(marker))
    cache, _ = json.JSONDecoder().raw_decode(html, brace)
    cb = cache.get("chartbeat-toppages") or {}
    for qkey, entry in cb.items():
        try:
            q = json.loads(qkey)
        except Exception:
            q = {}
        if q.get("section") != section_name:
            continue
        if q.get("type") != "story":
            continue
        data = (entry or {}).get("data") or {}
        for e in data.get("content_elements") or []:
            if len(items) >= PER_BUCKET:
                break
            head = e.get("headlines") or {}
            title = head.get("basic") or head.get("mobile") or ""
            url = canon_url(
                "https://www.chosun.com",
                e.get("canonical_url") or e.get("website_url") or "",
            )
            credits = (e.get("credits") or {}).get("by") or []
            author = ""
            if credits and isinstance(credits[0], dict):
                author = credits[0].get("name") or ""
            typ = opinion_type(title, url)
            pub = iso_to_kst_date(e.get("display_date")) or chosun_url_date(url)
            dedupe_add(
                items, seen,
                make_item("chosun", category, title, url, typ, author=author,
                          rank_type="인기", published_date=pub),
                PER_BUCKET,
            )
    if not items:
        raise ValueError(f"chartbeat-toppages에 {section_name} story 없음")
    return items


def parse_chosun_rss(xml_text, category, limit=PER_BUCKET):
    """조선일보 공식 섹션 RSS — 최신순 기사의 제목·링크·발행일 메타데이터만 읽는다. 본문은 읽지 않는다."""
    items, seen = [], set()
    try:
        root = ET.fromstring((xml_text or "").strip())
    except Exception as e:  # noqa: BLE001
        raise ValueError(f"RSS 파싱 실패: {type(e).__name__}") from e
    for item in root.iter("item"):
        if len(items) >= limit:
            break
        title = clean(item.findtext("title") or "")
        link = clean(item.findtext("link") or item.findtext("guid") or "")
        url = canon_url("https://www.chosun.com", link)
        if not title or not url.startswith("http"):
            continue
        pub = rfc822_to_kst_date(item.findtext("pubDate") or "") or chosun_url_date(url)
        typ = opinion_type(title, url)
        dedupe_add(
            items, seen,
            make_item("chosun", category, title, url, typ,
                      rank_type="최신", published_date=pub),
            limit,
        )
    return items


def fetch_chosun():
    rss_by_cat = dict(CHOSUN_RSS)
    urls = [u for _, u, _ in CHOSUN_PAGES] + [u for _, u in CHOSUN_RSS]
    pages = parallel_get(urls, max_workers=8)
    cats, errors = {}, {}
    for category, url, section_name in CHOSUN_PAGES:
        html = pages.get(url)
        try:
            if not html:
                raise RuntimeError("페이지 요청 실패")
            items = parse_chosun_category(html, category, section_name)
        except Exception as e:  # noqa: BLE001
            cats[category] = []
            errors[category] = f"{type(e).__name__}: {e}"[:160]
            continue
        rss_url = rss_by_cat.get(category)
        if len(items) < PER_BUCKET and rss_url:
            if not pages.get(rss_url):
                errors["rss_" + category] = "RSS 요청 실패"
            else:
                try:
                    seen = seen_from(items)
                    for it in parse_chosun_rss(pages[rss_url], category):
                        dedupe_add(items, seen, it, PER_BUCKET)
                except Exception as e:  # noqa: BLE001
                    errors["rss_" + category] = f"{type(e).__name__}: {e}"[:160]
        cats[category] = items
    return cats, errors


# ---------------------------------------------------------------------------
# 중앙일보 — "많이 본 기사" ul.rank_list li.card TOP 5(인기) + 같은 페이지 최신 목록 최대 15건(최신) = 20건
# ---------------------------------------------------------------------------

JOONGANG_PAGES = [
    ("politics", "https://www.joongang.co.kr/politics"),
    ("economy", "https://www.joongang.co.kr/money"),
    ("society", "https://www.joongang.co.kr/society"),
    ("culture", "https://www.joongang.co.kr/culture"),
    ("column", "https://www.joongang.co.kr/opinion"),
]


def parse_joongang_category(html, category):
    items, seen = [], set()
    root = parse_dom(html)

    target = None
    for sec in iter_desc(root, tags={"section"}, cls_has="chain_wrap"):
        st = first_desc(sec, tags={"strong"}, cls_has="title")
        stitle = st.text() if st is not None else sec.text()[:40]
        if "많이 본" in stitle or "많이본" in stitle:
            target = sec
            break
    if target is None:
        raise ValueError("많이 본 기사 섹션 없음")

    rank_list = first_desc(target, tags={"ul"}, cls_has="rank_list")
    scope = rank_list if rank_list is not None else target
    for li in iter_desc(scope, tags={"li"}):
        if len(items) >= 5:
            break
        if "card" not in li.classes():
            continue
        h2 = first_desc(li, tags={"h2"}, cls_has="headline")
        a = first_desc(h2, tags={"a"}) if h2 is not None else None
        if a is None:
            continue
        title = a.text()
        url = canon_url("https://www.joongang.co.kr", a.get("href"))
        if not title or "/article/" not in url:
            continue
        date_el = first_desc(li, tags={"p"}, cls_has="date")
        pub = dot_date_to_iso(date_el.text()) if date_el is not None else ""
        typ = "사설" if title.startswith("[사설]") else "칼럼"
        author = ""
        m = re.match(r"^\[([^\]]+)\]\s*", title)
        if m and m.group(1).endswith("칼럼"):
            author = m.group(1)[: -len("칼럼")].strip()
        dedupe_add(
            items, seen,
            make_item("joongang", category, title, url, typ, author=author,
                      rank_type="인기", published_date=pub),
            5,
        )

    if not items:
        raise ValueError("많이 본 기사 카드 없음")

    # 부족한 건: 같은 페이지의 "최신기사" 목록에서 중복 제외 보충 (rank_type "최신")
    if len(items) < PER_BUCKET:
        for a in iter_desc(root, tags={"a"}):
            if len(items) >= PER_BUCKET:
                break
            act = a.get("data-evnt-act") or ""
            href = a.get("href") or ""
            if "최신기사" not in act or "/article/" not in href:
                continue
            title = a.text()
            if not title:
                continue
            url = canon_url("https://www.joongang.co.kr", href)
            typ = "사설" if title.startswith("[사설]") else "칼럼"
            author = ""
            m = re.match(r"^\[([^\]]+)\]\s*", title)
            if m and m.group(1).endswith("칼럼"):
                author = m.group(1)[: -len("칼럼")].strip()
            dedupe_add(
                items, seen,
                make_item("joongang", category, title, url, typ, author=author,
                          rank_type="최신", published_date=""),
                PER_BUCKET,
            )

    # 오피니언 면처럼 "최신기사 목록"이 없는 페이지: 같은 페이지의 다른 기사 목록 카드(사설·오늘의 칼럼 등)로 보충
    if len(items) < PER_BUCKET:
        for li in iter_desc(root, tags={"li"}, cls_has="card"):
            if len(items) >= PER_BUCKET:
                break
            if target is not None:
                cur = li
                inside = False
                while cur is not None:
                    if cur is target:
                        inside = True
                        break
                    cur = cur.parent
                if inside:
                    continue
            h2 = first_desc(li, tags={"h2"}, cls_has="headline")
            a = first_desc(h2, tags={"a"}) if h2 is not None else None
            if a is None:
                continue
            href = a.get("href") or ""
            if "/article/" not in href:
                continue
            title = a.text()
            if not title:
                continue
            url = canon_url("https://www.joongang.co.kr", href)
            date_el = first_desc(li, tags={"p"}, cls_has="date")
            pub = dot_date_to_iso(date_el.text()) if date_el is not None else ""
            typ = "사설" if title.startswith("[사설]") else "칼럼"
            author = ""
            m = re.match(r"^\[([^\]]+)\]\s*", title)
            if m and m.group(1).endswith("칼럼"):
                author = m.group(1)[: -len("칼럼")].strip()
            dedupe_add(
                items, seen,
                make_item("joongang", category, title, url, typ, author=author,
                          rank_type="최신", published_date=pub),
                PER_BUCKET,
            )
    return items


def fetch_joongang():
    pages = parallel_get([u for _, u in JOONGANG_PAGES], timeout=20, max_workers=5)
    cats, errors = {}, {}
    for category, url in JOONGANG_PAGES:
        html = pages.get(url)
        try:
            if not html:
                raise RuntimeError("페이지 요청 실패")
            cats[category] = parse_joongang_category(html, category)
        except Exception as e:  # noqa: BLE001
            cats[category] = []
            errors[category] = f"{type(e).__name__}: {e}"[:160]
    return cats, errors


# ---------------------------------------------------------------------------
# 동아일보 — 트렌드뉴스 일간(/daily) 5건(인기) + 주간(/weekly) 5건(주간) 합산
#            + 공식 섹션 RSS 최신순 보완(최신)으로 20건
# ---------------------------------------------------------------------------

DONGA_DAILY = "https://www.donga.com/news/TrendNews/daily"
DONGA_WEEKLY = "https://www.donga.com/news/TrendNews/weekly"
DONGA_FIELDS = {
    "정치": "politics",
    "경제": "economy",
    "사회": "society",
    "문화": "culture",
    "오피니언": "column",
}
# (카테고리, RSS 주소, 기사 주소의 섹션 경로) — RSS에 다른 분야 기사가 섞여 오므로 경로로 거른다.
DONGA_RSS = [
    ("politics", "https://rss.donga.com/politics.xml", "Politics"),
    ("economy", "https://rss.donga.com/economy.xml", "Economy"),
    ("society", "https://rss.donga.com/national.xml", "Society"),
    ("culture", "https://rss.donga.com/culture.xml", "Culture"),
    ("column", "https://rss.donga.com/editorials.xml", "Opinion"),
]


def parse_donga_trend(html):
    root = parse_dom(html)
    out = {k: [] for k in CAT_KEYS}
    for node in iter_desc(root, tags={"li"}, cls_has="field_news_node"):
        head = first_desc(node, tags={"h4"}, cls_has="tit")
        field = head.text() if head is not None else ""
        cat = DONGA_FIELDS.get(field)
        if not cat:
            continue
        body = first_desc(node, tags={"div"}, cls_has="field_news_body") or node
        seen = set()
        for a in collect_links(body, "/article/"):
            if len(out[cat]) >= 5:
                break
            title_el = first_desc(a, tags={"h5"}, cls_has="tit")
            title = title_el.text() if title_el is not None else ""
            if not title:
                continue
            url = canon_url("https://www.donga.com", a.get("href"))
            m = re.match(r"^\[([^\]]+)\]", title)
            author = ""
            if m and "/" in m.group(1):
                author = m.group(1).split("/")[-1].strip()
            typ = "사설" if title.startswith(("[사설]", "사설")) else "칼럼"
            item = make_item(
                "donga", cat, title, url, typ, author=author,
                rank_type="인기", published_date=donga_url_date(url),
            )
            dedupe_add(out[cat], seen, item, 5)
    return out


def parse_donga_rss(xml_text, category, section_seg, limit=PER_BUCKET):
    """동아일보 공식 섹션 RSS — 최신순 기사의 제목·링크·발행일 메타데이터만 읽는다. 본문·요약은 읽지 않는다."""
    items, seen = [], set()
    try:
        root = ET.fromstring((xml_text or "").strip())
    except Exception as e:  # noqa: BLE001
        raise ValueError(f"RSS 파싱 실패: {type(e).__name__}") from e
    for item in root.iter("item"):
        if len(items) >= limit:
            break
        title = clean(item.findtext("title") or "")
        link = clean(item.findtext("link") or item.findtext("guid") or "")
        url = canon_url("https://www.donga.com", link)
        if not title or "/article/" not in url:
            continue
        if f"/news/{section_seg}/" not in url:
            continue
        typ = "사설" if title.startswith(("[사설]", "사설")) else "칼럼"
        author = ""
        m = re.match(r"^\[([^\]]+)\]", title)
        if m and "/" in m.group(1):
            author = m.group(1).split("/")[-1].strip()
        pub = rfc822_to_kst_date(item.findtext("pubDate") or "") or donga_url_date(url)
        dedupe_add(
            items, seen,
            make_item("donga", category, title, url, typ, author=author,
                      rank_type="최신", published_date=pub),
            limit,
        )
    return items


def fetch_donga():
    rss_by_cat = {c: (u, seg) for c, u, seg in DONGA_RSS}
    pages = parallel_get([DONGA_DAILY, DONGA_WEEKLY], timeout=20, max_workers=2)
    daily_html = pages.get(DONGA_DAILY)
    weekly_html = pages.get(DONGA_WEEKLY)
    cats, errors = {}, {}
    daily = parse_donga_trend(daily_html) if daily_html else {k: [] for k in CAT_KEYS}
    weekly = parse_donga_trend(weekly_html) if weekly_html else {k: [] for k in CAT_KEYS}
    if not daily_html and not weekly_html:
        return {}, {k: "트렌드뉴스 페이지 요청 실패" for k in CAT_KEYS}
    rss_cache = {}
    for cat in CAT_KEYS:
        items, seen = [], set()
        for it in daily.get(cat) or []:
            dedupe_add(items, seen, dict(it), PER_BUCKET)
        for it in weekly.get(cat) or []:
            if len(items) >= PER_BUCKET:
                break
            w = dict(it)
            w["rank_type"] = "주간"
            dedupe_add(items, seen, w, PER_BUCKET)
        rss_url, seg = rss_by_cat[cat]
        if len(items) < PER_BUCKET:
            # 동아일보 RSS는 한 호스트에 동시 요청을 몰아 보내면 간헐적으로 거절돼 순차적으로 받아 온다.
            if rss_url not in rss_cache:
                try:
                    rss_cache[rss_url] = get_html(rss_url, timeout=15)
                except Exception:  # noqa: BLE001
                    rss_cache[rss_url] = None
            xml_text = rss_cache[rss_url]
            if not xml_text:
                errors["rss_" + cat] = "RSS 요청 실패"
            else:
                try:
                    for it in parse_donga_rss(xml_text, cat, seg):
                        dedupe_add(items, seen, it, PER_BUCKET)
                except Exception as e:  # noqa: BLE001
                    errors["rss_" + cat] = f"{type(e).__name__}: {e}"[:160]
        cats[cat] = items
        if not items:
            errors[cat] = "일간·주간 트렌드뉴스에서 해당 분야 없음"
    return cats, errors


# ---------------------------------------------------------------------------
# 한겨레 — "전체 많이 본 기사" ArticleAsideMostReadList_wrap TOP 10(인기)
#          + 공식 섹션 RSS 최신순 보완(최신)으로 20건
# ---------------------------------------------------------------------------

HANI_PAGES = [
    ("politics", "https://www.hani.co.kr/arti/politics"),
    ("economy", "https://www.hani.co.kr/arti/economy"),
    ("society", "https://www.hani.co.kr/arti/society"),
    ("culture", "https://www.hani.co.kr/arti/culture"),
    ("column", "https://www.hani.co.kr/arti/opinion"),
]
HANI_RSS = [
    ("politics", "https://www.hani.co.kr/rss/politics/"),
    ("economy", "https://www.hani.co.kr/rss/economy/"),
    ("society", "https://www.hani.co.kr/rss/society/"),
    ("culture", "https://www.hani.co.kr/rss/culture/"),
    ("column", "https://www.hani.co.kr/rss/opinion/"),
]


def parse_hani_category(html, category):
    items, seen = [], set()
    root = parse_dom(html)
    box = first_desc(root, tags={"div"}, cls_has="ArticleAsideMostReadList_wrap")
    if box is None:
        raise ValueError("ArticleAsideMostReadList_wrap 없음")
    for a in iter_desc(box, tags={"a"}, cls_has="ArticleAsideMostReadList_item"):
        if len(items) >= PER_BUCKET:
            break
        url = canon_url("https://www.hani.co.kr", a.get("href"))
        if "/arti/" not in url:
            continue
        title_el = first_desc(a, cls_has="ArticleAsideMostReadList_title")
        if title_el is not None:
            title = title_el.text()
        else:
            title = re.sub(r"^\d+\s*", "", a.text())
        if not title:
            continue
        num_el = first_desc(a, cls_has="ArticleAsideMostReadList_num")
        rank_text = num_el.text() if num_el is not None else ""
        if not rank_text:
            continue
        typ = opinion_type(title, url)
        dedupe_add(
            items, seen,
            make_item("hani", category, title, url, typ, rank_type="인기", published_date=""),
            PER_BUCKET,
        )
    if not items:
        raise ValueError("많이 본 기사 목록 없음")
    return items


def parse_hani_rss(xml_text, category, limit=PER_BUCKET):
    """한겨레 공식 섹션 RSS — 최신순 기사의 제목·링크 메타데이터만 읽는다. 본문·요약은 읽지 않는다.
    한겨레 RSS에는 발행일이 없어 날짜는 나중에 기사 <meta>만으로 채운다(attach_meta_dates)."""
    items, seen = [], set()
    try:
        root = ET.fromstring((xml_text or "").strip())
    except Exception as e:  # noqa: BLE001
        raise ValueError(f"RSS 파싱 실패: {type(e).__name__}") from e
    for item in root.iter("item"):
        if len(items) >= limit:
            break
        title = clean(item.findtext("title") or "")
        link = clean(item.findtext("link") or item.findtext("guid") or "")
        url = canon_url("https://www.hani.co.kr", link)
        if not title or "/arti/" not in url:
            continue
        typ = opinion_type(title, url)
        author = ""
        m = re.search(r"\[([^\]]*(?:기자|칼럼)[^\]]*)\]", title)
        if m:
            author = m.group(1)
        dedupe_add(
            items, seen,
            make_item("hani", category, title, url, typ, author=author,
                      rank_type="최신", published_date=""),
            limit,
        )
    return items


def fetch_hani():
    rss_by_cat = dict(HANI_RSS)
    urls = [u for _, u in HANI_PAGES] + [u for _, u in HANI_RSS]
    pages = parallel_get(urls, max_workers=8)
    cats, errors = {}, {}
    for category, url in HANI_PAGES:
        html = pages.get(url)
        try:
            if not html:
                raise RuntimeError("페이지 요청 실패")
            items = parse_hani_category(html, category)
        except Exception as e:  # noqa: BLE001
            cats[category] = []
            errors[category] = f"{type(e).__name__}: {e}"[:160]
            continue
        rss_url = rss_by_cat.get(category)
        if len(items) < PER_BUCKET and rss_url:
            if not pages.get(rss_url):
                errors["rss_" + category] = "RSS 요청 실패"
            else:
                try:
                    seen = seen_from(items)
                    for it in parse_hani_rss(pages[rss_url], category):
                        dedupe_add(items, seen, it, PER_BUCKET)
                except Exception as e:  # noqa: BLE001
                    errors["rss_" + category] = f"{type(e).__name__}: {e}"[:160]
        cats[category] = items
    return cats, errors


# ---------------------------------------------------------------------------
# 경향신문 — 실시간 TOP 20(article:section meta 로 5개 카테고리 분류, "실시간")
#            + 부족분은 공식 섹션 RSS에서 중복 제외 보충 ("최신")
# ---------------------------------------------------------------------------

KHAN_REALTIME = "https://www.khan.co.kr/realtime/articles"
KHAN_RSS = [
    ("politics", "https://www.khan.co.kr/rss/rssdata/politic_news.xml"),
    ("economy", "https://www.khan.co.kr/rss/rssdata/economy_news.xml"),
    ("society", "https://www.khan.co.kr/rss/rssdata/society_news.xml"),
    ("culture", "https://www.khan.co.kr/rss/rssdata/culture_news.xml"),
    ("column", "https://www.khan.co.kr/rss/rssdata/opinion_news.xml"),
]
KHAN_SECTION_MAP = {
    "정치": "politics",
    "경제": "economy",
    "사회": "society",
    "문화": "culture",
    "문화생활": "culture",
    "오피니언": "column",
}


def khan_section_to_cat(section):
    s = clean(section)
    if s in KHAN_SECTION_MAP:
        return KHAN_SECTION_MAP[s]
    for name, key in KHAN_SECTION_MAP.items():
        if name and name in s:
            return key
    return ""


def parse_khan_realtime(html):
    """실시간 랭킹 목록(전역 20건)에서 기사 (url, title) 만 뽑는다."""
    root = parse_dom(html)
    lst = None
    for d in iter_desc(root, tags={"div"}):
        if d.get("id") == "dataList" or ("realtime" in d.classes() and "list" in d.classes()):
            lst = d
            break
    scope = lst or root
    out, seen = [], set()
    for a in collect_links(scope, "/article/"):
        url = canon_url("https://www.khan.co.kr", a.get("href"))
        if "/article/" not in url or url in seen:
            continue
        title = clean(a.get("title") or a.text())
        if not title:
            continue
        seen.add(url)
        out.append((url, title))
    return out


def classify_khan_urls(urls):
    """실시간 기사 URL의 category 를 article:section meta 로 판별(모르는 URL만 요청)."""
    need = [u for u in urls if not CAT_CACHE.get(u)]
    if need:
        pages = parallel_get(need, timeout=6, max_workers=6)
        for u in need:
            html = pages.get(u)
            if not html:
                continue
            cat = khan_section_to_cat(extract_meta_section(html))
            if cat:
                CAT_CACHE[u] = cat
    return {u: CAT_CACHE.get(u, "") for u in urls}


def parse_khan_rss(xml_text, category):
    items, seen = [], set()
    try:
        root = ET.fromstring(xml_text.strip())
    except Exception as e:  # noqa: BLE001
        raise ValueError(f"RSS 파싱 실패: {type(e).__name__}") from e
    for item in root.iter("item"):
        if len(items) >= PER_BUCKET:
            break
        title = clean(item.findtext("title") or "")
        link = clean(item.findtext("link") or item.findtext("guid") or "")
        url = canon_url("https://www.khan.co.kr", link)
        if not title or "/article/" not in url:
            continue
        cat_name = clean(item.findtext("category") or "")
        typ = "사설" if "사설" in cat_name or title.startswith(("[사설]", "사설")) else "칼럼"
        creator = ""
        for el in item:
            if el.tag.endswith("creator") and (el.text or "").strip():
                creator = clean(el.text)
        pub = ""
        for el in item:
            if el.tag.endswith("date") or el.tag == "pubDate":
                pub = iso_to_kst_date(el.text) or rfc822_to_kst_date(el.text)
                if pub:
                    break
        if not pub:
            pub = khan_url_date(url)
        author = creator
        m = re.search(r"\[([^\]]*(?:기자|칼럼)[^\]]*)\]", title)
        if not author and m:
            author = m.group(1)
        dedupe_add(
            items, seen,
            make_item("khan", category, title, url, typ, author=author,
                      rank_type="최신", published_date=pub),
            PER_BUCKET,
        )
    return items


def fetch_khan():
    rss_urls = [u for _, u in KHAN_RSS]
    pages = parallel_get([KHAN_REALTIME] + rss_urls, max_workers=6)
    cats = {k: [] for k in CAT_KEYS}
    errors = {}

    realtime_html = pages.get(KHAN_REALTIME)
    if realtime_html:
        try:
            pairs = parse_khan_realtime(realtime_html)
            cat_map = classify_khan_urls([u for u, _ in pairs])
            seen_map = {k: set() for k in CAT_KEYS}
            for url, title in pairs:
                cat = cat_map.get(url, "")
                if not cat:
                    continue
                typ = "사설" if title.startswith(("[사설]", "사설")) else "칼럼"
                author = ""
                m = re.search(r"\[([^\]]*(?:기자|칼럼)[^\]]*)\]", title)
                if m:
                    author = m.group(1)
                dedupe_add(
                    cats[cat], seen_map[cat],
                    make_item("khan", cat, title, url, typ, author=author,
                              rank_type="실시간", published_date=khan_url_date(url)),
                    PER_BUCKET,
                )
        except Exception as e:  # noqa: BLE001
            errors["realtime"] = f"{type(e).__name__}: {e}"[:160]
    else:
        errors["realtime"] = "실시간 페이지 요청 실패"

    # 부족분: 공식 섹션 RSS 보충 (rank_type "최신")
    for category, rss_url in KHAN_RSS:
        if len(cats[category]) >= PER_BUCKET:
            continue
        xml_text = pages.get(rss_url)
        if not xml_text:
            if not cats[category]:
                errors[category] = "RSS 요청 실패"
            continue
        try:
            supp = parse_khan_rss(xml_text, category)
            seen = seen_from(cats[category])
            for it in supp:
                dedupe_add(cats[category], seen, it, PER_BUCKET)
        except Exception as e:  # noqa: BLE001
            if not cats[category]:
                errors[category] = f"{type(e).__name__}: {e}"[:160]

    for cat in CAT_KEYS:
        if not cats[cat]:
            errors.setdefault(cat, "실시간·RSS 모두에서 해당 분야 없음")
    return cats, errors


# Display order matches the filter chips.
SOURCES = [
    ("chosun", "조선일보", "조선", fetch_chosun),
    ("joongang", "중앙일보", "중앙", fetch_joongang),
    ("donga", "동아일보", "동아", fetch_donga),
    ("khan", "경향신문", "경향", fetch_khan),
    ("hani", "한겨레", "한겨레", fetch_hani),
]
FETCHERS = {key: fn for key, _, _, fn in SOURCES}
NAMES = {key: name for key, name, _, _ in SOURCES}
SHORTS = {key: short for key, _, short, _ in SOURCES}


# ---------------------------------------------------------------------------
# merge + write
# ---------------------------------------------------------------------------

def load_previous(path):
    try:
        with open(path, "r", encoding="utf-8") as f:
            doc = json.load(f)
        if isinstance(doc, dict) and isinstance(doc.get("items"), list):
            return doc
    except Exception:
        pass
    return None


def previous_slices(prev):
    """이전 문서를 (source, category) 슬라이스로 나눈다."""
    out = {}
    if not prev:
        return out
    for it in prev.get("items") or []:
        if isinstance(it, dict) and it.get("source") and it.get("category") in CAT_KEYS:
            out.setdefault((it["source"], it["category"]), []).append(it)
    for k in out:
        out[k].sort(key=lambda x: x.get("rank") or 0)
    return out


def previous_outlets(prev):
    out = {}
    if not prev:
        return out
    for o in prev.get("outlets") or []:
        if isinstance(o, dict) and o.get("key"):
            out[o["key"]] = o
    return out


def seed_caches(prev):
    """이전 JSON에서 날짜·카테고리 캐시를 채운다."""
    DATE_CACHE.clear()
    CAT_CACHE.clear()
    if not prev:
        return
    for it in prev.get("items") or []:
        if not isinstance(it, dict):
            continue
        u = it.get("url") or ""
        if not u:
            continue
        if it.get("published_date") and u not in DATE_CACHE:
            DATE_CACHE[u] = it["published_date"]
        if it.get("source") == "khan" and it.get("category") in CAT_KEYS and u not in CAT_CACHE:
            CAT_CACHE[u] = it["category"]


def signature(doc):
    """updated_at 등 시각 필드를 뺀 내용 서명 — 변경분이 있을 때만 커밋하려고 쓴다."""
    if not doc:
        return ""
    slim = {
        "outlets": [
            (o.get("key"), o.get("count"), o.get("status"), o.get("updated_at"))
            for o in (doc.get("outlets") or [])
        ],
        "items": [
            (
                it.get("source"), it.get("category"), it.get("id"), it.get("rank"),
                it.get("type"), it.get("title"), it.get("url"), it.get("author"),
                it.get("rank_type"), it.get("published_date"),
            )
            for it in (doc.get("items") or [])
        ],
    }
    return hashlib.sha256(
        json.dumps(slim, ensure_ascii=False, sort_keys=True).encode("utf-8")
    ).hexdigest()


def collect_all():
    """다섯 신문사를 병렬 수집. 반환: {key: (status, payload_or_error)}"""
    results = {}
    with ThreadPoolExecutor(max_workers=5) as ex:
        futs = {ex.submit(FETCHERS[key]): key for key, *_ in SOURCES}
        for f in as_completed(futs):
            key = futs[f]
            try:
                cats, errors = f.result()
                if any(cats.get(k) for k in CAT_KEYS):
                    results[key] = ("ok", (cats, errors))
                else:
                    results[key] = ("empty", (cats, errors))
            except Exception as e:  # noqa: BLE001
                results[key] = ("error", f"{type(e).__name__}: {e}"[:160])
    return results


def fill_missing_dates(results):
    """모든 신문사 결과 중 날짜가 비어 있는 기사의 날짜만 메타에서 채운다."""
    all_items = []
    for key, (status, payload) in results.items():
        if status != "ok":
            continue
        cats, _errors = payload
        for cat in CAT_KEYS:
            for it in cats.get(cat) or []:
                if isinstance(it, dict) and not it.get("published_date"):
                    all_items.append(it)
    if all_items:
        attach_meta_dates(all_items)


def build_document(results, prev, now_epoch):
    prev_slices = previous_slices(prev)
    prev_outlets = previous_outlets(prev)

    items_out = []
    outlets_out = []
    warnings = []
    ok_sources = 0

    for key, name, short, _fn in SOURCES:
        status, payload = results.get(key, ("error", "수집 시도 없음"))
        cats = {}
        errors = {}
        if status in ("ok", "empty"):
            cats, errors = payload
        else:
            errors = {c: str(payload) for c in CAT_KEYS}

        fresh_total = 0
        stale_cats = 0
        prev_total = 0
        counts = {}
        outlet_updated = now_epoch

        for cat in CAT_KEYS:
            cat_name = CAT_NAMES[cat]
            fresh_items = []
            for it in cats.get(cat) or []:
                if not isinstance(it, dict):
                    continue
                if not (it.get("url") or "").startswith("http") or not it.get("title"):
                    continue
                fresh_items.append(it)

            if fresh_items:
                chosen = fresh_items
                slice_status_ok = True
                # 보완(RSS·최신 목록)이 일시 실패해 20건을 못 채웠으면 직전 슬라이스의 '최신' 항목으로
                # 중복 없이 채운다. 인기·주간·실시간 같은 공식 순위는 직전 값으로 채우지 않는다.
                if len(fresh_items) < PER_BUCKET:
                    rss_err = errors.get("rss_" + cat)
                    if rss_err:
                        warnings.append(
                            f"{name} {cat_name} 보완 소스 일부 실패 — 직전 '최신' 항목으로 보충 ({rss_err})"
                        )
                    prev_slice = prev_slices.get((key, cat), [])
                    if prev_slice:
                        seen = seen_from(chosen)
                        for it in prev_slice:
                            if len(chosen) >= PER_BUCKET:
                                break
                            if not isinstance(it, dict) or (it.get("rank_type") or "") != "최신":
                                continue
                            if not (it.get("url") or "").startswith("http") or not it.get("title"):
                                continue
                            dedupe_add(chosen, seen, dict(it), PER_BUCKET)
            else:
                prev_slice = prev_slices.get((key, cat), [])
                if prev_slice:
                    chosen = prev_slice
                    slice_status_ok = False
                    stale_cats += 1
                    err_detail = errors.get(cat) or errors.get("realtime") or (
                        str(payload) if status not in ("ok", "empty") else "수집 결과 없음"
                    )
                    warnings.append(
                        f"{name} {cat_name} 수집 실패 — 직전 정상 데이터 {len(prev_slice)}건 유지 "
                        f"({err_detail})"
                    )
                else:
                    chosen = []
                    slice_status_ok = False
                    if errors.get(cat):
                        warnings.append(
                            f"{name} {cat_name} 수집 실패 — 보관 중인 데이터 없음 ({errors.get(cat)})"
                        )

            # 게재일이 90일을 넘긴 기사는 목록에서 뺀다(뉴스 및 잡지 정책: 최근 3개월 이내 콘텐츠).
            # 남은 기사는 순서를 유지한 채 1..N으로 다시 번호를 매긴다.
            fresh_chosen = [
                it for it in chosen
                if isinstance(it, dict) and is_fresh(it.get("published_date"), now_epoch)
            ]
            fresh_count = 0
            for idx, it in enumerate(fresh_chosen[:PER_BUCKET], 1):
                if not isinstance(it, dict):
                    continue
                url = it.get("url") or ""
                title = it.get("title") or ""
                if not url.startswith("http") or not title:
                    continue
                fresh_count += 1
                # type 배지(사설/칼럼)는 오피니언 랭킹(칼럼 카테고리)에서만 의미가 있다.
                # 다른 카테고리(정치·경제·사회·문화예술)는 일반 기사이므로 "기사"로 둔다.
                if cat == "column":
                    if it.get("type") in ("사설", "칼럼"):
                        typ_out = it["type"]
                    else:
                        typ_out = "사설" if title.strip().startswith("[사설]") else "칼럼"
                else:
                    typ_out = "기사"
                items_out.append({
                    "id": it.get("id") or f"{key}-{idx}",
                    "source": key,
                    "source_name": name,
                    "source_short": short,
                    "category": cat,
                    "rank": idx,
                    "type": typ_out,
                    "title": title,
                    "url": url,
                    "author": it.get("author") or "",
                    "rank_type": it.get("rank_type") or "",
                    "published_date": it.get("published_date") or "",
                })
            counts[cat] = fresh_count
            if slice_status_ok:
                fresh_total += fresh_count
            else:
                prev_total += fresh_count

        if fresh_total > 0:
            ok_sources += 1
        total = fresh_total + prev_total
        if fresh_total > 0 and stale_cats == 0:
            outlet_status = "ok"
            outlet_updated = now_epoch
        elif fresh_total > 0 and stale_cats > 0:
            outlet_status = "partial"
            outlet_updated = now_epoch
        elif prev_total > 0:
            outlet_status = "stale"
            outlet_updated = int((prev_outlets.get(key) or {}).get("updated_at") or 0)
        else:
            outlet_status = "error"
            outlet_updated = 0

        outlets_out.append({
            "key": key,
            "name": name,
            "short": short,
            "count": total,
            "counts": counts,
            "updated_at": int(outlet_updated),
            "status": outlet_status,
        })

    updated_at = int(now_epoch)
    doc = {
        "updated_at": updated_at,
        "updated_at_kst": datetime.datetime.fromtimestamp(updated_at, KST).strftime("%Y-%m-%d %H:%M"),
        "categories": [{"key": k, "name": n} for k, n in CATEGORIES],
        "outlets": outlets_out,
        "items": items_out,
    }
    return doc, warnings, ok_sources


def main(argv=None):
    ap = argparse.ArgumentParser(description="5대 신문 5대 카테고리 인기 기사 메타데이터 수집")
    ap.add_argument("--out", default=DEFAULT_OUT, help="출력 JSON 경로 (docs/data/opinions.json)")
    ap.add_argument("--force", action="store_true", help="변경이 없어도 파일을 다시 쓴다")
    args = ap.parse_args(argv)

    out_path = args.out
    prev = load_previous(out_path)
    seed_caches(prev)
    now_epoch = int(time.time())

    results = collect_all()
    fill_missing_dates(results)
    doc, warnings, ok_sources = build_document(results, prev, now_epoch)

    for w in warnings:
        print(f"::warning::{w}")

    if ok_sources == 0:
        msg = "다섯 신문사 모두 수집에 실패했습니다 — 기존 데이터를 유지하고 종료합니다."
        print(f"::error::{msg}")
        for key, name, _short, _fn in SOURCES:
            st, payload = results.get(key, ("error", ""))
            if st in ("ok", "empty"):
                _cats, errs = payload
                detail = "; ".join(f"{CAT_NAMES.get(k, k)}: {v}" for k, v in errs.items())
                print(f"  - {name}: {detail or st}")
            else:
                print(f"  - {name}: {st} / {payload}")
        try:
            summary = os.environ.get("GITHUB_STEP_SUMMARY")
            if summary:
                with open(summary, "a", encoding="utf-8") as f:
                    f.write("### 5대 사설·칼럼 수집 결과\n\n" + f"- 전체 실패: {msg}\n")
        except Exception:
            pass
        return 1

    changed = args.force or prev is None or signature(doc) != signature(prev)
    if not changed:
        print("변경 없음 — docs/data/opinions.json 을 그대로 둡니다.")
    else:
        os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
        tmp = out_path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(doc, f, ensure_ascii=False, indent=2)
            f.write("\n")
        os.replace(tmp, out_path)
        print(f"저장 완료: {out_path} ({len(doc['items'])}건, updated_at_kst={doc['updated_at_kst']})")

    for o in doc["outlets"]:
        counts = " ".join(f"{CAT_NAMES[c]}:{o['counts'].get(c, 0)}" for c in CAT_KEYS)
        print(f"- {o['name']} ({o['key']}): {o['count']}건 ({counts}) · status={o['status']}")

    try:
        summary = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary:
            lines = ["### 5대 사설·칼럼 수집 결과", "", f"- 기준 시각(KST): {doc['updated_at_kst']}", ""]
            lines.append("| 언론사 | " + " | ".join(CAT_NAMES[c] for c in CAT_KEYS) + " | 합계 | 상태 |")
            lines.append("| --- | " + " | ".join("---:" for _ in CAT_KEYS) + " | ---: | --- |")
            for o in doc["outlets"]:
                lines.append(
                    f"| {o['name']} | " + " | ".join(str(o["counts"].get(c, 0)) for c in CAT_KEYS) +
                    f" | {o['count']} | {o['status']} |"
                )
            lines.append("")
            if warnings:
                lines.append("경고:")
                for w in warnings:
                    lines.append(f"- {w}")
            lines.append("")
            with open(summary, "a", encoding="utf-8") as f:
                f.write("\n".join(lines))
    except Exception:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
