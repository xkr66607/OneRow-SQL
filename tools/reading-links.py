"""Probe the public reading-list links for one release. No login or user input."""
from concurrent.futures import ThreadPoolExecutor
from collections import Counter
from datetime import date
from pathlib import Path
from urllib.parse import urlsplit, urljoin, urldefrag, quote
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError
import argparse
import html
import json
import re
import threading
import time


ROOT = Path(__file__).resolve().parents[1]
PUBLIC = (
    '.edu.cn', '.gov.cn', '.gov', '.edu', '.ac.uk', 'hep.com.cn', 'icourse163.org',
    '12371.cn', 'who.int', 'openstax.org', 'stat.ethz.ch', 'openlogicproject.org',
    'ryjiaoyu.com', 'cmpedu.com', 'otexts.com', 'mooc.cn',
    'apastyle.apa.org', 'dictionary.cambridge.org', 'help.autodesk.com',
    'item.xhsd.com', 'library.xujc.com', 'www.buptpress.com', 'www.bipm.org',
)


def external(url):
    parts = urlsplit(url)
    host = parts.hostname
    return (parts.scheme == 'https' and host and not parts.username and not parts.password
            and parts.port in (443, None) and any(host == suffix or host.endswith(
                suffix if suffix.startswith('.') else '.' + suffix) for suffix in PUBLIC))


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def assess(url):
    safe = urldefrag(url)[0]
    result = {'date': str(date.today()), 'link': url, 'code': 0, 'status': 'unverified'}
    opener = build_opener(NoRedirect())
    for _ in range(4):
        if not external(safe):
            return dict(result, reason='outside reference list')
        # The request is read-only, with no cookies from a user's browser.
        req = Request(quote(safe, safe=':/?=&;%+-~@,$!()*\''), headers={
            'User-Agent': 'Mozilla/5.0 (compatible; ShiwenReadingList/1.0; course link check)',
            'Accept': 'text/html,application/pdf;q=0.9,*/*;q=0.5',
        })
        try:
            with opener.open(req, timeout=13) as response:
                result['code'] = response.status
                data = response.read(96000)
                result['format'] = response.headers.get_content_type()
                if data.startswith(b'%PDF-'):
                    return dict(result, status='pdf')
                charset = response.headers.get_content_charset()
                if not charset:
                    m = re.search(rb'charset\s*=\s*["\']?([\w-]+)',data[:5000],re.I)
                    charset = m[1].decode('ascii') if m else 'utf-8'
                decoded = data.decode(charset, errors='replace')
                title = re.search(r'<title[^>]*>(.*?)</title\s*>', decoded, flags=re.I|re.S)
                if title:
                    name = re.sub(r'\s+', ' ', html.unescape(title[1])).strip()[:130]
                    result['title'] = name
                    if name and not re.search(r'(404|过期|不存在|安全验证|未找到|验证码|拦截|拒绝|访问限制|登录|captcha|verifying|denied|not found|just a moment|attention required)', name, re.I):
                        result['status'] = 'page'
                return result
        except HTTPError as e:
            result['code'] = e.code
            if e.code not in (301,302,303,307,308) or not e.headers.get('Location'):
                return dict(result, reason='HTTP')
            safe = urljoin(safe, e.headers['Location'])
        except Exception as error:
            return dict(result, reason=type(error).__name__)
    return dict(result, reason='redirect limit')


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--report', required=True, help='A new report under work/')
    parser.add_argument('--reuse', help='Reuse same-day results for unchanged addresses')
    opts = parser.parse_args()
    dest = (ROOT / opts.report).resolve()
    if not dest.is_relative_to(ROOT / 'work') or dest.exists() or not dest.parent.is_dir():
        parser.error('Choose a new filename in an existing work directory.')
    directory = ROOT / 'curriculum'
    def rows(p):
        return json.loads(p.read_text(encoding='utf-8'))
    address = {}
    for c in rows(directory / 'directory.json'):
        for s in rows(directory / (c['id']+'.json'))['sources']:
            address.setdefault(s['url'], []).append(c['id'] + '/' + s['id'])
    cached = {}
    if opts.reuse:
        prev = (ROOT / opts.reuse).resolve()
        assert prev.is_relative_to(ROOT / 'work')
        cached = {v['link']:v for v in rows(prev) if v['date']==str(date.today()) and v['status']!='unverified'}
    limits = {urlsplit(url).hostname:threading.Lock() for url in address}
    def check(url):
        row = cached.get(url)
        if row is None:
            with limits[urlsplit(url).hostname]:
                row = assess(url)
                time.sleep(.55)
        return dict(row, refs=address[url])
    with ThreadPoolExecutor(max_workers=6) as pool:
        results = list(pool.map(check, sorted(address)))
    with dest.open('x',encoding='utf-8') as out:
        json.dump(results,out,ensure_ascii=False,indent=2)
    assert len(rows(dest))==len(address)
    print(len(results),'distinct addresses.',dict(Counter(r['status'] for r in results)))
    print('A responding page does not verify an edition, content, licensing or full-text access.')


if __name__ == '__main__':
    run()
