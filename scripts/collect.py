#!/usr/bin/env python3
"""5대 신문(조선일보·중앙일보·동아일보·경향신문·한겨레) 인기 사설·칼럼 메타데이터 수집기.

- 기사 본문은 절대 수집·저장하지 않는다. 제목·유형(사설/칼럼)·필진·날짜·인기 순위·
  원문 URL 같은 메타데이터만 모아 docs/data/opinions.json 에 쓴다.
- 한 언론사가 일시적으로 실패(차단·타임아웃·구조 변경)하면 ::warning:: 로그만 남기고
  직전 정상 데이터를 그대로 유지한다(exit 0). 다섯 곳이 모두 실패할 때만 exit 1.
- 파싱 규칙은 미니앱(mini-apps/opinion-ranking/app.py)의 5개 언론사 파서를 그대로 옮긴 것이다.
"""

import argparse
import datetime
import hashlib
import json
import os
import re
import sys
import time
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

TIMEOUT = 10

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


def make_item(source, title, url, typ, author="", rank_type="", published_date=""):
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
        pub = ""
    return {
        "id": f"{source}-{digest}",
        "type": typ,
        "title": clip(title, 220),
        "url": url,
        "author": clip(author, 60),
        "rank_type": clip(rank_type, 20),
        "published_date": pub,
    }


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
# 발행일(published_date, YYYY-MM-DD KST) 추출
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
        m = re.match(r"^(\d{4}-\d{2}-\d{2})", s)
        return m.group(1) if m else ""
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


def attach_meta_dates(items, timeout=5):
    """URL에 날짜가 없는 기사(중앙일보·한겨레)의 발행일만 기사 페이지 메타에서 채운다."""
    if not items:
        return items
    missing = []
    seen_missing = set()
    for it in items:
        if not isinstance(it, dict):
            continue
        u = it.get("url") or ""
        if u and not it.get("published_date") and u not in seen_missing:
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
        with ThreadPoolExecutor(max_workers=min(8, len(missing))) as ex:
            futs = {ex.submit(fetch_date, u): u for u in missing}
            for f in as_completed(futs):
                u = futs[f]
                try:
                    d = f.result()
                except Exception:
                    d = ""
                if d:
                    found[u] = d
    except Exception:
        pass
    for it in items:
        if isinstance(it, dict) and not it.get("published_date"):
            it["published_date"] = found.get(it.get("url") or "", "") or ""
    return items


def dedupe_add(items, seen, item, limit):
    if not item or len(items) >= limit:
        return
    if item["url"] in seen:
        return
    seen.add(item["url"])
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


# ---------------------------------------------------------------------------
# 조선일보 — Fusion.contentCache > chartbeat-toppages (section 오피니언)
# ---------------------------------------------------------------------------

def parse_chosun(html):
    items, seen = [], set()
    marker = "Fusion.contentCache="
    pos = html.find(marker)
    if pos >= 0:
        brace = html.find("{", pos + len(marker))
        try:
            cache, _ = json.JSONDecoder().raw_decode(html, brace)
            cb = cache.get("chartbeat-toppages") or {}
            for qkey, entry in cb.items():
                try:
                    q = json.loads(qkey)
                except Exception:
                    q = {}
                if q.get("section") != "오피니언":
                    continue
                data = (entry or {}).get("data") or {}
                for e in data.get("content_elements") or []:
                    if len(items) >= 7:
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
                    path = urlsplit(url).path
                    typ = "사설" if "/editorial/" in path or title.strip().startswith("[사설]") else "칼럼"
                    pub = iso_to_kst_date(e.get("display_date")) or chosun_url_date(url)
                    dedupe_add(
                        items, seen,
                        make_item("chosun", title, url, typ, author=author, published_date=pub),
                        7,
                    )
        except Exception:
            items = []

    if not items:
        # HTML 폴백: 오피니언 면의 사설·칼럼 링크
        try:
            root = parse_dom(html)
            for a in collect_links(root, "/opinion/"):
                if len(items) >= 7:
                    break
                title = a.text()
                if len(title) < 6:
                    continue
                url = canon_url("https://www.chosun.com", a.get("href"))
                path = urlsplit(url).path
                if not re.search(
                    r"^/opinion/(editorial|column|chosun_column|taepyeongro|manmulsang|"
                    r"specialist_column|desk|contribution)/\d{4}/\d{2}/\d{2}/", path
                ):
                    continue
                typ = "사설" if "/editorial/" in path or title.startswith("[사설]") else "칼럼"
                dedupe_add(items, seen, make_item("chosun", title, url, typ, published_date=chosun_url_date(url)), 7)
        except Exception:
            pass
    return items


def fetch_chosun():
    return parse_chosun(get_html("https://www.chosun.com/opinion/"))


# ---------------------------------------------------------------------------
# 중앙일보 — "오피니언 많이 본 기사" section.chain_wrap
# ---------------------------------------------------------------------------

def parse_joongang(html):
    items, seen = [], set()
    root = parse_dom(html)

    def add_from(container, limit=5):
        for a in collect_links(container, "/article/"):
            if len(items) >= limit:
                break
            title = a.text()
            if not title:
                continue
            url = canon_url("https://www.joongang.co.kr", a.get("href"))
            typ = "사설" if title.startswith("[사설]") else "칼럼"
            author = ""
            m = re.match(r"^\[([^\]]+)\]\s*", title)
            if m and m.group(1).endswith("칼럼"):
                author = m.group(1)[: -len("칼럼")].strip()
            dedupe_add(items, seen, make_item("joongang", title, url, typ, author=author), limit)

    target = None
    for sec in iter_desc(root, tags={"section"}, cls_has="chain_wrap"):
        text = sec.text()
        if "오피니언 많이 본 기사" in text or ("오피니언" in text and "많이 본" in text):
            target = sec
            break
    if target is not None:
        add_from(target, 5)

    if not items:
        # 폴백: 페이지 안에서 사설·칼럼 표시가 있는 기사 링크
        for a in collect_links(root, "/article/"):
            if len(items) >= 5:
                break
            title = a.text()
            if not title:
                continue
            if not (title.startswith("[사설]") or "칼럼" in title or "시선" in title or "노트북" in title):
                continue
            url = canon_url("https://www.joongang.co.kr", a.get("href"))
            typ = "사설" if title.startswith("[사설]") else "칼럼"
            dedupe_add(items, seen, make_item("joongang", title, url, typ), 5)
    return items


def fetch_joongang():
    items = parse_joongang(get_html("https://www.joongang.co.kr/opinion"))
    return attach_meta_dates(items)


# ---------------------------------------------------------------------------
# 동아일보 — "최근 인기 사설·칼럼" (div.weekly_popuplar_wrap)
# ---------------------------------------------------------------------------

def parse_donga(html):
    items, seen = [], set()
    root = parse_dom(html)

    wrap = None
    for h in iter_desc(root, tags={"h2", "h3", "strong"}):
        text = h.text()
        if "인기 사설" in text and ("최근" in text or "인기" in text):
            wrap = find_ancestor(h, tags={"div"}, cls_has="weekly_popuplar_wrap") or (h.parent.parent if h.parent else None)
            break

    if wrap is not None:
        for art in iter_desc(wrap, tags={"article"}, cls_has="news_card"):
            if len(items) >= 5:
                break
            a = None
            for h4 in iter_desc(art, tags={"h4"}, cls_has="tit"):
                a = first_desc(h4, tags={"a"})
                if a is not None:
                    break
            if a is None:
                a = first_desc(art, tags={"a"})
            if a is None:
                continue
            title = a.text()
            url = canon_url("https://www.donga.com", a.get("href"))
            cate_el = first_desc(art, cls_has="cate")
            cate = cate_el.text() if cate_el is not None else ""
            typ = "사설" if cate == "사설" or title.startswith("[사설]") else "칼럼"
            author = ""
            m = re.match(r"^\[([^\]]+)\]", title)
            if m and "/" in m.group(1):
                author = m.group(1).split("/")[-1].strip()
            elif cate and cate not in ("사설", "칼럼", "만평"):
                author = cate
            dedupe_add(items, seen, make_item("donga", title, url, typ, author=author, published_date=donga_url_date(url)), 5)

    if not items:
        for a in collect_links(root, "/news/Opinion/article/"):
            if len(items) >= 5:
                break
            title = a.text()
            if len(title) < 8:
                continue
            url = canon_url("https://www.donga.com", a.get("href"))
            typ = "사설" if title.startswith("[사설]") else "칼럼"
            dedupe_add(items, seen, make_item("donga", title, url, typ, published_date=donga_url_date(url)), 5)
    return items


def fetch_donga():
    return parse_donga(get_html("https://www.donga.com/news/Opinion"))


# ---------------------------------------------------------------------------
# 한겨레 — "오피니언 전체 많이 본 기사" (ArticleAsideMostReadList_wrap)
# ---------------------------------------------------------------------------

def parse_hani(html):
    items, seen = [], set()
    root = parse_dom(html)
    box = first_desc(root, tags={"div"}, cls_has="ArticleAsideMostReadList_wrap")
    scope = box if box is not None else root

    links = collect_links(scope, "/arti/opinion/")
    if not links and box is not None:
        links = [a for a in iter_desc(box, tags={"a"}) if a.get("href")]
    for a in links:
        if len(items) >= 10:
            break
        url = canon_url("https://www.hani.co.kr", a.get("href"))
        if "/arti/opinion/" not in url:
            continue
        title_el = first_desc(a, cls_has="title")
        if title_el is not None:
            title = title_el.text()
        else:
            title = re.sub(r"^\d+\s*", "", a.text())
        if not title:
            continue
        typ = "사설" if "/editorial/" in urlsplit(url).path or title.startswith("[사설]") else "칼럼"
        dedupe_add(items, seen, make_item("hani", title, url, typ), 10)

    if not items:
        for a in collect_links(root, "/arti/opinion/"):
            if len(items) >= 10:
                break
            title = re.sub(r"^\d+\s*", "", a.text())
            if len(title) < 8:
                continue
            url = canon_url("https://www.hani.co.kr", a.get("href"))
            typ = "사설" if "/editorial/" in urlsplit(url).path or title.startswith("[사설]") else "칼럼"
            dedupe_add(items, seen, make_item("hani", title, url, typ), 10)
    return items


def fetch_hani():
    items = parse_hani(get_html("https://www.hani.co.kr/arti/opinion"))
    return attach_meta_dates(items)


# ---------------------------------------------------------------------------
# 경향신문 — 실시간 랭킹에서 오피니언을 우선 추출, 부족하면 오피니언 면 대표 기사로 보충
# ---------------------------------------------------------------------------

KHAN_REALTIME = "https://www.khan.co.kr/realtime/articles"
KHAN_OPINION = "https://www.khan.co.kr/opinion"

KHAN_COLUMN_WORDS = (
    "칼럼", "기자", "여적", "사설", "시선", "노트", "이야기", "길섶", "소소월드",
    "클리닉", "처방", "백서", "관찰", "일기", "세상", "생각", "비평", "리뷰", "만평",
)
KHAN_NON_OPINION = ("속보", "현장", "단독", "포토", "영상", "그래픽", "인포그래픽", "리얼미터", "종합", "계속")


def is_khan_opinion_title(title):
    t = clean(title)
    if t.startswith(("사설", "여적", "[사설]", "[여적]")):
        return True
    for br in re.findall(r"\[([^\]]+)\]", t):
        if any(w in br for w in KHAN_NON_OPINION):
            continue
        if any(w in br for w in KHAN_COLUMN_WORDS):
            return True
    return False


def parse_khan(realtime_html, opinion_html):
    items, seen = [], set()
    limit = 7

    # 1) 실시간 인기 기사 중 오피니언/칼럼/사설 (rank_type = "실시간 인기")
    if realtime_html:
        try:
            root = parse_dom(realtime_html)
            lst = None
            for d in iter_desc(root, tags={"div"}, cls_has="realtime"):
                if "list" in d.classes():
                    lst = d
                    break
            lst = lst or root
            for a in collect_links(lst, "/article/"):
                if len(items) >= limit:
                    break
                title = clean(a.get("title") or a.text())
                if not is_khan_opinion_title(title):
                    continue
                url = canon_url("https://www.khan.co.kr", a.get("href"))
                typ = "사설" if title.startswith(("[사설]", "사설")) else "칼럼"
                author = ""
                m = re.search(r"\[([^\]]*(?:기자|칼럼)[^\]]*)\]", title)
                if m:
                    author = m.group(1)
                dedupe_add(
                    items, seen,
                    make_item("khan", title, url, typ, author=author, rank_type="실시간 인기", published_date=khan_url_date(url)),
                    limit,
                )
        except Exception:
            pass

    # 2) 오피니언 면 대표 기사: 사설 → 여적 → 칼럼 (rank_type = "주요 오피니언")
    if opinion_html and len(items) < limit:
        try:
            root = parse_dom(opinion_html)

            def add_article(a, typ, author=""):
                title = clean(a.get("title") or a.text())
                url = canon_url("https://www.khan.co.kr", a.get("href"))
                dedupe_add(
                    items, seen,
                    make_item("khan", title, url, typ, author=author, rank_type="주요 오피니언", published_date=khan_url_date(url)),
                    limit,
                )

            # 오늘의 사설
            for h3 in iter_desc(root, tags={"h3"}):
                if h3.text() == "사설":
                    box = h3.parent
                    if box is not None:
                        for a in collect_links(box, "/article/"):
                            add_article(a, "사설")
                    break

            # 오늘의 여적 (칼럼 유형)
            yeo = first_desc(root, cls_has="yeojeok")
            if yeo is not None:
                for a in collect_links(yeo, "/article/"):
                    add_article(a, "칼럼", author="여적")
                    break

            # 오늘의 칼럼
            for h in iter_desc(root, tags={"h2", "h3"}):
                if h.text() == "칼럼":
                    sec = find_ancestor(h, tags={"section"}) or h.parent
                    if sec is not None:
                        for art in iter_desc(sec, tags={"article"}):
                            a = first_desc(art, tags={"a"})
                            if a is None or "/article/" not in a.get("href"):
                                continue
                            issue = first_desc(art, cls_has="issue")
                            author = issue.text() if issue is not None else ""
                            add_article(a, "칼럼", author=author)
                    break
        except Exception:
            pass

    return items


def fetch_khan():
    pages = {}
    with ThreadPoolExecutor(max_workers=2) as ex:
        futs = {
            ex.submit(get_html, KHAN_REALTIME, 8): "realtime",
            ex.submit(get_html, KHAN_OPINION, 8): "opinion",
        }
        for f in as_completed(futs):
            name = futs[f]
            try:
                pages[name] = f.result()
            except Exception:
                pages[name] = ""
    if not pages.get("realtime") and not pages.get("opinion"):
        raise RuntimeError("khan fetch failed")
    return parse_khan(pages.get("realtime", ""), pages.get("opinion", ""))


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


def previous_items_by_source(prev):
    out = {}
    if not prev:
        return out
    for it in prev.get("items") or []:
        if isinstance(it, dict) and it.get("source"):
            out.setdefault(it["source"], []).append(it)
    return out


def previous_outlets(prev):
    out = {}
    if not prev:
        return out
    for o in prev.get("outlets") or []:
        if isinstance(o, dict) and o.get("key"):
            out[o["key"]] = o
    return out


def signature(doc):
    """updated_at 등 시각 필드를 뺀 내용 서명 — 변경분이 있을 때만 커밋하려고 쓴다."""
    if not doc:
        return ""
    slim = {
        "outlets": [
            (o.get("key"), o.get("count"), o.get("status"))
            for o in (doc.get("outlets") or [])
        ],
        "items": [
            (
                it.get("source"), it.get("id"), it.get("rank"), it.get("type"),
                it.get("title"), it.get("url"), it.get("author"),
                it.get("rank_type"), it.get("published_date"),
            )
            for it in (doc.get("items") or [])
        ],
    }
    return hashlib.sha256(
        json.dumps(slim, ensure_ascii=False, sort_keys=True).encode("utf-8")
    ).hexdigest()


def collect_all():
    """다섯 언론사를 병렬 수집. 반환: {key: (status, items_or_error)}"""
    results = {}
    with ThreadPoolExecutor(max_workers=5) as ex:
        futs = {ex.submit(FETCHERS[key]): key for key, *_ in SOURCES}
        for f in as_completed(futs):
            key = futs[f]
            try:
                items = f.result()
                if items:
                    results[key] = ("ok", items)
                else:
                    results[key] = ("empty", "수집된 기사가 없습니다")
            except Exception as e:  # noqa: BLE001
                results[key] = ("error", f"{type(e).__name__}: {e}"[:160])
    return results


def build_document(results, prev, now_epoch):
    prev_items = previous_items_by_source(prev)
    prev_outlets = previous_outlets(prev)

    items_out = []
    outlets_out = []
    warnings = []
    ok_count = 0

    for key, name, short, _fn in SOURCES:
        status, payload = results.get(key, ("error", "수집 시도 없음"))
        if status == "ok":
            ok_count += 1
            outlet_items = payload
            outlet_status = "ok"
            updated = now_epoch
        elif prev_items.get(key):
            outlet_items = prev_items[key]
            outlet_status = "stale"
            updated = int((prev_outlets.get(key) or {}).get("updated_at") or 0)
            warnings.append(f"{name} 수집 실패 — 직전 정상 데이터 {len(outlet_items)}건 유지 ({payload})")
        else:
            outlet_items = []
            outlet_status = "error"
            updated = 0
            warnings.append(f"{name} 수집 실패 — 보관 중인 데이터 없음 ({payload})")

        fresh = []
        for idx, it in enumerate(outlet_items, 1):
            if not isinstance(it, dict):
                continue
            url = it.get("url") or ""
            title = it.get("title") or ""
            if not url.startswith("http") or not title:
                continue
            fresh.append({
                "id": it.get("id") or f"{key}-{idx}",
                "source": key,
                "source_name": name,
                "source_short": short,
                "rank": idx,
                "type": it.get("type") if it.get("type") in ("사설", "칼럼") else "칼럼",
                "title": title,
                "url": url,
                "author": it.get("author") or "",
                "rank_type": it.get("rank_type") or "",
                "published_date": it.get("published_date") or "",
            })
        items_out.extend(fresh)
        outlets_out.append({
            "key": key,
            "name": name,
            "short": short,
            "count": len(fresh),
            "updated_at": int(updated),
            "status": outlet_status,
        })

    updated_at = int(now_epoch)
    doc = {
        "updated_at": updated_at,
        "updated_at_kst": datetime.datetime.fromtimestamp(updated_at, KST).strftime("%Y-%m-%d %H:%M"),
        "outlets": outlets_out,
        "items": items_out,
    }
    return doc, warnings, ok_count


def main(argv=None):
    ap = argparse.ArgumentParser(description="5대 신문 인기 사설·칼럼 메타데이터 수집")
    ap.add_argument("--out", default=DEFAULT_OUT, help="출력 JSON 경로 (docs/data/opinions.json)")
    ap.add_argument("--force", action="store_true", help="변경이 없어도 파일을 다시 쓴다")
    args = ap.parse_args(argv)

    out_path = args.out
    prev = load_previous(out_path)
    now_epoch = int(time.time())

    results = collect_all()
    doc, warnings, ok_count = build_document(results, prev, now_epoch)

    for w in warnings:
        print(f"::warning::{w}")

    if ok_count == 0:
        msg = "다섯 언론사 모두 수집에 실패했습니다 — 기존 데이터를 유지하고 종료합니다."
        print(f"::error::{msg}")
        for key, name, _short, _fn in SOURCES:
            print(f"  - {name}: {results.get(key, ('error', ''))[1]}")
        if hasattr(sys, "stdout"):
            pass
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
        print(f"- {o['name']} ({o['key']}): {o['count']}건 · status={o['status']}")
        if o["status"] != "ok":
            st, err = results.get(o["key"], ("error", ""))
            print(f"    상세: {st} / {err}")

    try:
        summary = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary:
            lines = ["### 5대 사설·칼럼 수집 결과", "", f"- 기준 시각(KST): {doc['updated_at_kst']}", ""]
            lines.append("| 언론사 | 수집 건수 | 상태 |")
            lines.append("| --- | ---: | --- |")
            for o in doc["outlets"]:
                lines.append(f"| {o['name']} | {o['count']} | {o['status']} |")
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
