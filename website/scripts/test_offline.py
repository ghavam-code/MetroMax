"""Exercise the published forms with the local server unavailable in Chromium."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
from playwright.sync_api import sync_playwright


class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def main():
    site = Path(__file__).resolve().parents[1] / "site"
    with ThreadingHTTPServer(("127.0.0.1", 0), partial(Quiet, directory=str(site))) as server, sync_playwright() as pw:
        Thread(target=server.serve_forever, daemon=True).start()
        host = f"http://127.0.0.1:{server.server_port}"
        browser = pw.chromium.launch(channel="chrome")
        context = browser.new_context(viewport={"width": 360, "height": 780})
        page = context.new_page()
        page.on("pageerror", lambda error: print(str(error)[:100]))
        page.goto(host)
        page.wait_for_function("navigator.serviceWorker.controller !== null", timeout=15000)
        server.shutdown()
        context.set_offline(True)
        for prefix in ["/", "/en/"]:
            for name in ["index", "tehran", "karaj", "mashhad", "isfahan", "shiraz", "tabriz"]:
                page.goto(host + prefix + name + ".html", timeout=7000)
                page.wait_for_selector("#station-list option", state="attached", timeout=3000)
                page.evaluate("""() => {
                  const names = document.querySelectorAll('#station-list option');
                  document.querySelector('#route-from').value = names[0].value;
                  document.querySelector('#route-to').value = names[names.length - 1].value;
                  document.querySelector('#route-form').requestSubmit();
                }""")
                page.wait_for_selector(".route-leg", state="attached", timeout=3000)
                page.locator("#route-swap").evaluate("b => b.click()")
                assert page.locator("#route-result").is_hidden()
                print(prefix + name, "ok", page.evaluate("document.documentElement.scrollWidth"))
        browser.close()


if __name__ == "__main__":
    main()
