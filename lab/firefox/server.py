"""Serve only the fictional course pages over USB loopback."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parent
ASSETS = ROOT.parents[1] / 'app/src/main/assets/sync_demo'
PAGES = {f'/{code}-{kind}.xhtml' for code in ('CS301','CSL302','HS303')
         for kind in ('attendance','marks')}


class Lab(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == '/courses.html':
            page = (ROOT / 'semester.html').read_text().replace('<!-- dashboard -->',
                ET.tostring(ET.parse(ASSETS / 'dashboard.xhtml').find('.//table'), encoding='unicode', method='html'))
        elif self.path in PAGES:
            page = (ASSETS / self.path[1:]).read_text()
        elif self.path == '/revision.xhtml':
            # Unique fractional score distinguishes the browser transfer from bundled data.
            page = (ASSETS / 'updated-CS301-marks.xhtml').read_text().replace('<td>27</td>', '<td>28.5</td>')
        else:
            self.send_error(404)
            return
        data = page.encode()
        self.send_response(200)
        self.send_header('Content-Type', 'text/html; charset=utf-8')
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == '__main__':
    ThreadingHTTPServer(('127.0.0.1', 8766), Lab).serve_forever()
