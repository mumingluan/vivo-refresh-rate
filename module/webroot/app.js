'use strict';
const ROOT = '/data/adb/modules/vivo_refresh_rate';
const $ = id => document.getElementById(id);
let apps = [], selected = new Set(), saved = new Set(), busy = false, ready = false, callbackId = 0;
function exec(command) {
  return new Promise((resolve, reject) => {
    if (!window.ksu || typeof ksu.exec !== 'function') return reject(new Error('请从 KSU 模块页面打开此 WebUI。'));
    const key = 'vrrCallback' + (++callbackId);
    const timeout = setTimeout(() => { delete window[key]; reject(new Error('操作超时，请稍后刷新列表确认结果。')); }, 45000);
    window[key] = (code, stdout, stderr) => {
      clearTimeout(timeout); delete window[key];
      if (code !== 0) reject(new Error(String(stderr || stdout || '执行失败，请重试。').trim()));
      else { try { resolve(JSON.parse(stdout)); } catch (_) { reject(new Error('模块返回了无法识别的结果，请检查模块是否完整安装。')); } }
    };
    try { ksu.exec(command, '{}', key); }
    catch (e) { clearTimeout(timeout); delete window[key]; reject(e); }
  });
}
function message(text, error = false) { $('status').textContent = text; $('status').classList.toggle('error', error); }
function controls() {
  const dirty = selected.size !== saved.size || [...selected].some(x => !saved.has(x));
  $('count').textContent = `已选择 ${selected.size} 个应用${dirty ? ' · 未保存' : ''}`;
  $('save').disabled = busy || !ready;
  $('save').textContent = busy ? '正在处理…' : '保存并应用';
  $('reload').disabled = busy; $('search').disabled = busy || !ready; $('selectedOnly').disabled = busy || !ready;
  document.querySelectorAll('.app input').forEach(input => { input.disabled = busy; });
}
function render() {
  const query = $('search').value.trim().toLocaleLowerCase(), only = $('selectedOnly').checked;
  const visible = apps.filter(a => (!only || selected.has(a.packageName)) && (a.label + ' ' + a.packageName).toLocaleLowerCase().includes(query));
  const fragment = document.createDocumentFragment();
  for (const app of visible) {
    const row = document.createElement('label'); row.className = 'app';
    const text = document.createElement('span'); text.className = 'text';
    const name = document.createElement('span'); name.className = 'name'; name.textContent = app.label;
    const pkg = document.createElement('span'); pkg.className = 'package'; pkg.textContent = app.packageName;
    text.append(name, pkg);
    const check = document.createElement('input'); check.type = 'checkbox'; check.checked = selected.has(app.packageName); check.disabled = busy;
    check.setAttribute('aria-label', app.label + '，启用 144Hz');
    check.addEventListener('change', () => {
      if (check.checked) selected.add(app.packageName); else selected.delete(app.packageName);
      if ($('selectedOnly').checked) render();
      controls();
    });
    row.append(text, check); fragment.append(row);
  }
  $('apps').replaceChildren(fragment); $('empty').hidden = visible.length !== 0 || !ready;
  controls();
}
async function load() {
  if (busy) return;
  busy = true; controls(); $('apps').setAttribute('aria-busy', 'true'); message('正在读取用户应用…');
  try {
    const result = await exec(`sh ${ROOT}/refreshctl.sh list`);
    apps = result.apps.sort((a,b) => a.label.localeCompare(b.label, 'zh-CN'));
    saved = new Set(result.selected); selected = new Set(saved); ready = true; render();
    message(`共 ${apps.length} 个用户应用。勾选后点击保存，退出页面前记得保存。`);
  } catch (e) { message(e.message, true); }
  finally { busy = false; $('apps').setAttribute('aria-busy', 'false'); controls(); }
}
async function save() {
  if (busy || !ready) return;
  busy = true; controls(); message('正在更新并校验系统策略…');
  try {
    // Android package identifiers are ASCII; JSON is passed as base64, never shell code.
    const encoded = btoa(JSON.stringify([...selected].sort()));
    const result = await exec(`sh ${ROOT}/refreshctl.sh apply '${encoded}'`);
    saved = new Set(result.selected); selected = new Set(saved);
    message(result.message); render();
  } catch (e) { message(e.message, true); }
  finally { busy = false; controls(); }
}
$('search').addEventListener('input', render);
$('selectedOnly').addEventListener('change', render);
$('reload').addEventListener('click', load);
$('save').addEventListener('click', save);
load();
