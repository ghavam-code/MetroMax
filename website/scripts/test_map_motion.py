"""Exercise drag rendering, layout cost and the direct Line 7 hop in local Chrome."""
from test_offline import Quiet, ThreadingHTTPServer, Thread, partial, Path, sync_playwright


def main():
    site = Path(__file__).resolve().parents[1] / "site"
    with ThreadingHTTPServer(("127.0.0.1", 0), partial(Quiet, directory=str(site))) as server, sync_playwright() as pw:
        Thread(target=server.serve_forever, daemon=True).start()
        browser = pw.chromium.launch(channel="chrome")
        for cores, width in [(2, 360), (8, 1200)]:
            context = browser.new_context(viewport={"width": width, "height": 780}, service_workers="block")
            page = context.new_page()
            errors = []
            page.on("pageerror", lambda exc: errors.append(str(exc)))
            page.add_init_script(f"Object.defineProperty(navigator,'hardwareConcurrency',{{value:{cores}}})")
            if cores == 2:
                context.new_cdp_session(page).send("Emulation.setCPUThrottlingRate", {"rate": 4})
            for name in ["index", "tehran"]:
                for mode in ["geo", "schematic"]:
                    page.goto(f"http://127.0.0.1:{server.server_port}/{name}.html")
                    page.evaluate("m=>sessionStorage.setItem('metromax-map-style',m)", mode)
                    page.reload()
                    page.locator("#map").scroll_into_view_if_needed()
                    page.wait_for_selector("#map svg.ready", timeout=7000)
                    page.evaluate("document.fonts.ready")
                    page.locator(".map-tools button").first.evaluate("b=>b.click()")
                    page.wait_for_timeout(400)
                    rect = page.locator("#map svg").bounding_box()
                    x, y = rect["x"] + rect["width"] / 2, rect["y"] + rect["height"] / 2
                    page.mouse.move(x, y)
                    page.mouse.down()
                    page.evaluate("""() => {
                      window.calls = 0;
                      const orig = SVGGraphicsElement.prototype.getBBox;
                      SVGGraphicsElement.prototype.getBBox = function(){ calls++; return orig.call(this); };
                    }""")
                    page.mouse.move(x + 54, y + 15, steps=10)
                    page.wait_for_timeout(100)
                    info = page.evaluate("""() => {
                      const canvas = document.querySelector('#map canvas');
                      return [canvas.hidden, calls, canvas.width, canvas.clientWidth,
                        canvas.getContext('2d').getImageData(0,0,canvas.width,canvas.height).data.some(v=>v)];
                    }""")
                    print(cores, name, mode, info, errors, flush=True)
                    assert not info[0] and info[1] == 0 and info[4] and not errors
                    if cores == 2:
                        assert abs(info[2] - info[3] * .75) <= 1
                    page.mouse.up()
                    assert page.locator("#map canvas").is_hidden()
                    if mode == "schematic":
                        assert page.evaluate("""() => {
                          const map = METRO_MAP.schematic;
                          const endpoints = map.names.filter(s=>['توحید','مدافعان سلامت'].includes(s.n));
                          return map.lines.find(l=>l.id==='tehran-7').d.split('M').some(segment=>{
                            const pts=segment.trim().split(' L');
                            return pts.length===2 && endpoints.length===2 && endpoints.every(s=>
                              pts.includes(s.x.toFixed(1)+' '+s.y.toFixed(1)));
                          });
                        }""")
            context.close()
        browser.close()
        server.shutdown()


if __name__ == "__main__":
    main()
