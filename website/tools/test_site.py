"""Static checks for the object-storage release, without a browser or network."""
import json
import re
import unittest
import xml.etree.ElementTree as ET
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlsplit

SITE = Path(__file__).resolve().parents[1] / 'site'
ROOT = 'https://metromaxiran.ir/'


class Page(HTMLParser):
    def __init__(self, path):
        super().__init__()
        self.tags = []
        self.content = {}
        self.feed(path.read_text(encoding='utf8'))

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))

    def handle_data(self, data):
        if self.tags:
            tag, attrs = self.tags[-1]
            if tag in ('title', 'h1') or attrs.get('type') == 'application/ld+json':
                self.content.setdefault(tag, []).append(data.strip())

    def select(self, tag, **attrs):
        return [a for t, a in self.tags if t == tag and attrs.items() <= a.items()]


class SiteTest(unittest.TestCase):
    def test_routes(self):
        pages = {ROOT + ('' if f == SITE / 'index.html' else f.relative_to(SITE).as_posix()): Page(f)
                 for f in SITE.rglob('*.html')}
        urls = [n.text for n in ET.parse(SITE / 'sitemap.xml').findall('.//{*}loc')]
        self.assertCountEqual(urls, set(pages) - {ROOT + '404.html', ROOT + 'en/404.html'})
        self.assertIn('Sitemap: ' + ROOT + 'sitemap.xml', (SITE / 'robots.txt').read_text())
        seen = set()
        for url, page in pages.items():
            english = url.startswith(ROOT + 'en/')
            name = url.rsplit('/', 1)[-1] or 'index.html'
            fa = ROOT if name == 'index.html' else ROOT + name
            en = ROOT + 'en/' + name
            self.assertTrue(page.select('html', lang='en' if english else 'fa',
                                        dir='ltr' if english else 'rtl'))
            self.assertTrue(page.select('a', href=urlsplit(fa if english else en).path,
                                        hreflang='fa' if english else 'en'))
            alternates = [(a['hreflang'], a['href']) for a in page.select('link', rel='alternate')]
            self.assertCountEqual(alternates, [('en', en), ('fa', fa), ('x-default', fa)]
                                  if url in urls else [])
            self.assertEqual(len(page.select('h1')), 1)
            for _, attrs in page.tags:
                ref = attrs.get('href') or attrs.get('src')
                if not ref:
                    continue
                target = urlsplit(urljoin(url, ref))
                if target.netloc != urlsplit(ROOT).netloc:
                    continue
                path = target.path[1:] or 'index.html'
                self.assertTrue((SITE / path).is_file(), ref)
                if target.fragment:
                    self.assertTrue(any(a.get('id') == target.fragment
                                        for _, a in pages[ROOT + target.path[1:]].tags), ref)
            if url not in urls:
                self.assertTrue(page.select('meta', name='robots', content='noindex'))
                continue
            self.assertFalse(page.select('meta', name='robots'))
            self.assertEqual([a['href'] for a in page.select('link', rel='canonical')], [url])
            self.assertTrue(page.select('meta', property='og:url', content=url))
            for value in (page.content['title'][0], page.content['h1'][0],
                          page.select('meta', name='description')[0]['content']):
                self.assertTrue(value)
                self.assertNotIn(value, seen)
                seen.add(value)
            schema = json.loads(page.content['script'][0])
            self.assertEqual(schema['@type'], 'WebSite' if name == 'index.html' else 'BreadcrumbList')
            for item in schema.get('itemListElement', []):
                self.assertIn(item['item'], urls)

    def test_city_directory(self):
        home = Page(SITE / 'index.html')
        names = {'tehran': 'تهران', 'karaj': 'کرج', 'mashhad': 'مشهد',
                 'isfahan': 'اصفهان', 'shiraz': 'شیراز', 'tabriz': 'تبریز'}
        markup = (SITE / 'index.html').read_text(encoding='utf8')
        self.assertLess(markup.index('id="map-sec"'), markup.index('id="cities"'))
        self.assertLess(markup.index('id="city-5"'), markup.index('id="network"'))
        self.assertNotIn('وضعیت شبکه بر اساس سابقه', markup)
        cards = [a['data-city'] for a in home.select('article') if 'data-city' in a]
        self.assertEqual(cards, ['تهران و کرج', 'مشهد', 'اصفهان', 'شیراز', 'تبریز'])
        self.assertEqual(sum(a.get('id') == 'cities' for _, a in home.tags), 1)
        for slug, name in names.items():
            path = slug + '.html'
            self.assertTrue(home.select('a', href='/' + path))
            page = Page(SITE / path)
            self.assertIn(name, page.content['h1'][0])
            self.assertTrue(page.select('a', href='/#cities'))
            self.assertTrue(page.select('a', href='/#get'))
            self.assertTrue(page.select('meta', property='og:title', content=page.content['title'][0]))
            self.assertEqual(json.loads(page.content['script'][0])['itemListElement'][-1]['item'], ROOT + path)

    def test_asset_version(self):
        version = (SITE.parent / 'ASSET_VERSION').read_text(encoding='utf8').strip()
        self.assertRegex(version, r'^[0-9]{8}-[0-9]+$')
        stamp = 'v=' + version
        for path in SITE.rglob('*.html'):
            text = path.read_text(encoding='utf8')
            self.assertIn('<!-- asset-boot -->', text, path.name)
            self.assertIn('var version = "' + version + '"', text, path.name)
            self.assertIn('window.METROMAX_ASSET_VERSION = version', text, path.name)
            page = Page(path)
            for tag, attrs in page.tags:
                ref = attrs.get('href') or attrs.get('src')
                if not ref or ref.startswith(('http://', 'https://', 'mailto:', '#')):
                    continue
                local = urlsplit(ref)
                if local.path.lower().endswith(('.css', '.js', '.png', '.jpg', '.jpeg', '.webp', '.svg', '.woff2', '.webmanifest')):
                    self.assertIn(stamp, local.query, ref)
        for path in (SITE / 'assets' / 'css').glob('*.css'):
            for match in re.finditer(r'url\((["\']?)(?!data:)([^"\')]+)\1\)', path.read_text(encoding='utf8')):
                self.assertIn(stamp, match.group(2), path.name)
        worker = (SITE / 'sw.js').read_text(encoding='utf8')
        self.assertIn('ASSET_VERSION = "' + version + '"', worker)
        self.assertIn('skipWaiting', worker)
