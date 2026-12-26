"""Headless WebUI interaction checks with a mocked KSU bridge, no phone writes."""
from pathlib import Path
import base64, functools, http.server, json, threading
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT/'build/webui-qa'
OUT.mkdir(parents=True, exist_ok=True)
class Quiet(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args): pass
server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), functools.partial(Quiet, directory=ROOT/'module/webroot'))
threading.Thread(target=server.serve_forever, daemon=True).start()
fixture = {'apps': [{'packageName':'com.example.game','label':'恋与深空'},
                    {'packageName':'com.example.player','label':'音乐播放器'},
                    {'packageName':'com.example.reader','label':'Reader'}], 'selected':['com.example.game']}
bridge = '''window.fixture = FIXTURE; window.commands=[]; window.failSave=false;
window.ksu={exec(command, options, callback){
 commands.push(command);
 setTimeout(()=>{
  if(command.endsWith(' list')) return window[callback](0,JSON.stringify(fixture),'');
  if(window.failSave) return window[callback](1,'','模拟 RMS 接口不可用');
  let selected=JSON.parse(atob(command.match(/apply '([^']+)'/)[1]));
  fixture.selected=selected; window[callback](0,JSON.stringify({ok:true,selected,message:'已应用。切出并重新进入目标应用后生效'}),'');
 },20);
}};'''.replace('FIXTURE', json.dumps(fixture, ensure_ascii=False))
try:
 with sync_playwright() as p:
  browser=p.chromium.launch(channel='chrome', headless=True)
  page=browser.new_page(viewport={'width':390,'height':844},device_scale_factor=1,color_scheme='dark')
  page.add_init_script(bridge)
  page.goto(f'http://127.0.0.1:{server.server_port}/')
  page.wait_for_function("document.querySelectorAll('.app').length===3")
  assert page.locator('#save').is_enabled()
  page.locator('#search').fill('恋与深空')
  assert page.locator('.app').count()==1
  page.screenshot(path=OUT/'mobile-dark.png',full_page=True)
  assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
  page.locator('.app input').uncheck()
  page.locator('#save').click()
  page.wait_for_function("document.querySelector('#status').textContent.startsWith('已应用')")
  assert page.evaluate('fixture.selected.length')==0
  page.locator('.app input').check()
  page.evaluate('window.failSave=true')
  page.locator('#save').click()
  page.wait_for_function("document.querySelector('#status').classList.contains('error')")
  assert page.locator('.app input').is_checked()
  assert '未保存' in page.locator('#count').inner_text()
  page.evaluate('window.failSave=false')
  page.locator('#save').click()
  page.wait_for_function("document.querySelector('#status').textContent.startsWith('已应用')")
  page.locator('#search').fill('')
  page.locator('#selectedOnly').check()
  assert page.locator('.app').count()==1
  page.locator('#search').fill('doesnotexist')
  assert page.locator('#empty').is_visible()
  page.locator('#search').fill('')
  page.locator('#selectedOnly').uncheck()
  page.wait_for_function('!busy && ready')
  page.set_viewport_size({'width':1000,'height':800});page.emulate_media(color_scheme='light')
  page.screenshot(path=OUT/'desktop-light.png',full_page=True)
  assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
  browser.close()
 print('PASS search, selection, save, error retention, retry, selected-only, empty state, mobile/desktop overflow')
finally: server.shutdown()
