// Node harness for the discussion auto-send bridge logic.
// Run: node tests/bridge-send.test.js
// Loads bridge.js with a minimal fake DOM and tests:
//  - classifySendLabel (safe chat-send vs dangerous lookalikes)
//  - __musengSendComposer (safe button clicked, dangerous never,
//    Enter fallback, busy composer untouched, no composer)
//  - __musengLastReply / __musengProbe
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const assert = require('assert');

let composer = null;
let buttons = [];
let assistantNodes = [];
let markdownNodes = [];
let proseNodes = [];

function fakeEl(opts) {
  const el = {
    tagName: opts.tag || 'BUTTON',
    innerText: opts.text || '',
    textContent: opts.text || '',
    value: opts.value,
    disabled: !!opts.disabled,
    parentElement: opts.parent || null,
    clicked: false,
    events: [],
    attrs: opts.attrs || {},
    getAttribute(name) { return this.attrs[name] || null; },
    setAttribute(name, v) { this.attrs[name] = v; },
    getBoundingClientRect() {
      return opts.rect || { left: 0, top: 0, width: 60, height: 40 };
    },
    focus() { this.focused = true; },
    click() { this.clicked = true; },
    dispatchEvent(ev) { this.events.push(ev.type); return true; },
  };
  return el;
}

const appendedStyles = [];
const documentStub = {
  hidden: true, // keep the bridge scan loop inert
  readyState: 'complete',
  body: { innerText: 'halaman chat muse yang sudah login dan cukup panjang' },
  documentElement: { appendChild(el) { appendedStyles.push(el); } },
  head: { appendChild(el) { appendedStyles.push(el); } },
  getElementById(id) {
    return appendedStyles.find((el) => el.id === id) || null;
  },
  createElement(tag) { return { tagName: tag.toUpperCase() }; },
  querySelector(sel) { return sel.includes('main') ? {} : null; },
  querySelectorAll(sel) {
    if (sel.includes('textarea')) return composer ? [composer] : [];
    if (sel.includes('data-message-author-role="assistant"')) return assistantNodes;
    if (sel.includes('prose')) return proseNodes;
    if (sel.includes('.markdown')) return markdownNodes;
    if (sel.includes('button')) return buttons;
    return [];
  },
  addEventListener() {},
  execCommand() { return false; },
};

class FakeEvent {
  constructor(type, opts) { this.type = type; Object.assign(this, opts || {}); }
}

const sandbox = {
  console,
  setTimeout,
  clearTimeout,
  document: documentStub,
  location: { href: 'https://muse.ai/' },
  MutationObserver: class { observe() {} },
  Event: FakeEvent,
  InputEvent: FakeEvent,
  PointerEvent: FakeEvent,
  MouseEvent: FakeEvent,
  KeyboardEvent: FakeEvent,
  HTMLTextAreaElement: function () {},
  HTMLInputElement: function () {},
  getComputedStyle() {
    return { display: 'block', visibility: 'visible', opacity: '1' };
  },
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;
// Capture bridge -> native messages (token placeholder is literal
// in the un-substituted source).
const nativeMessages = [];
sandbox.MusengBridge = {
  postMessage(token, json) { nativeMessages.push({ token, json }); },
  getConfig() {
    return JSON.stringify({ autoApprove: false, mode: 'once',
      guardSensitive: true, autoChoice: 'off',
      autoContinue: false, autoRetry: false });
  },
};
const TOK = '__MUSENG_TOKEN__';
vm.createContext(sandbox);

const bridgeSrc = fs.readFileSync(
  path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'bridge.js'),
  'utf8');
vm.runInContext(bridgeSrc, sandbox);

// Scroll fix CSS terpasang sekali: pan-y + sheet maks 85dvh.
assert.strictEqual(appendedStyles.length, 1);
assert.strictEqual(appendedStyles[0].id, 'museng-scroll-fix');
assert(appendedStyles[0].textContent.includes('touch-action:pan-y'));
assert(appendedStyles[0].textContent.includes('max-height:85dvh'));
console.log('scroll fix CSS: OK');

const T = sandbox.__musengTest;
assert(T && T.classifySendLabel, 'classifySendLabel exposed for tests');

// --- classifySendLabel ---
for (const safe of ['Send', 'Kirim', 'Send message', 'Kirim pesan',
                    'send prompt', 'Kirim chat']) {
  assert.strictEqual(T.classifySendLabel(safe), 'safe', safe);
}
for (const danger of ['Kirim uang', 'Send money', 'Kirim email',
                      'Send email', 'Bayar sekarang', 'Pay now', 'Transfer',
                      'Hapus', 'Delete', 'Kirim file', 'Bagikan lokasi',
                      'Share location', 'Checkout']) {
  assert.strictEqual(T.classifySendLabel(danger), 'danger', danger);
}
for (const unknown of ['Kirim sekarang', 'Send now', 'Lanjut', 'Tinjau',
                       'Allow once', '', 'Kirim pesan ke grup keluarga ini '
                       + 'sekarang juga ya tolong']) {
  assert.strictEqual(T.classifySendLabel(unknown), null, unknown);
}
console.log('classifySendLabel: OK');

// --- __musengSendComposer: safe button clicked ---
const container = fakeEl({ tag: 'DIV' });
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const dangerBtn = fakeEl({ text: 'Kirim uang', parent: container,
                           rect: { left: 310, top: 500, width: 60, height: 40 } });
const safeBtn = fakeEl({ text: '', attrs: { 'aria-label': 'Kirim pesan' },
                         parent: container,
                         rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [dangerBtn, safeBtn];
assert.strictEqual(sandbox.__musengSendComposer(TOK, 'halo tim'), 'SENT');
assert.strictEqual(composer.value, 'halo tim');
assert.strictEqual(safeBtn.clicked, true, 'safe send clicked');
assert.strictEqual(dangerBtn.clicked, false, 'dangerous never clicked');
console.log('send via safe button: OK');

// --- dangerous-only buttons -> Enter fallback, nothing clicked ---
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const onlyDanger = fakeEl({ text: 'Kirim email', parent: container,
                            rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [onlyDanger];
assert.strictEqual(sandbox.__musengSendComposer(TOK, 'halo lagi'), 'SENT_ENTER');
assert.strictEqual(onlyDanger.clicked, false);
assert(composer.events.includes('keydown'), 'Enter dispatched');
console.log('dangerous-only -> Enter fallback: OK');

// --- busy composer is never overwritten ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'draf saya sendiri',
                    parent: container });
buttons = [safeBtn];
safeBtn.clicked = false;
assert.strictEqual(sandbox.__musengSendComposer(TOK, 'prompt diskusi'),
                   'COMPOSER_BUSY');
assert.strictEqual(composer.value, 'draf saya sendiri');
assert.strictEqual(safeBtn.clicked, false);
console.log('busy composer untouched: OK');

// --- no composer ---
composer = null;
assert.strictEqual(sandbox.__musengSendComposer(TOK, 'x'), 'NOT_FOUND');
console.log('no composer: OK');

// --- __musengClickSend on pre-filled composer ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'sudah terisi', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const sendBtn2 = fakeEl({ text: 'Send', parent: container,
                          rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [sendBtn2];
assert.strictEqual(sandbox.__musengClickSend(TOK), 'SENT');
assert.strictEqual(sendBtn2.clicked, true);
console.log('clickSend pre-filled: OK');

// --- last reply + probe ---
assistantNodes = [
  fakeEl({ tag: 'DIV', text: 'balasan lama' }),
  fakeEl({ tag: 'DIV', text: 'balasan terbaru dari Muse' }),
];
assert.strictEqual(sandbox.__musengLastReply(TOK), 'balasan terbaru dari Muse');
assistantNodes = [];
markdownNodes = [fakeEl({ tag: 'DIV', text: 'dari markdown terakhir' })];
assert.strictEqual(sandbox.__musengLastReply(TOK), 'dari markdown terakhir');
markdownNodes = [];
documentStub.body.innerText = '';
assert.strictEqual(sandbox.__musengLastReply(TOK), '');
// DOM muse.ai tanpa selector lama: kandidat main/prose tertangkap.
proseNodes = [fakeEl({ tag: 'DIV',
  text: 'Halo, ini pembuka diskusi dari akun pertama.' })];
assert.strictEqual(sandbox.__musengLastReply(TOK),
  'Halo, ini pembuka diskusi dari akun pertama.');
let probe2 = JSON.parse(sandbox.__musengProbe(TOK));
assert.strictEqual(probe2.lastReplySource, 'main-prose');
assert(probe2.replyCandidateCount >= 1);
proseNodes = [];
// Fallback ekor body: potong sesudah echo bingkai, echo ditolak.
documentStub.body.innerText =
  'sidebar chat lama [Diskusi Tim My Muses — giliran 1 dari 2] '
  + 'instruksi panjang Aja yang memutuskan. '
  + 'Balasan nyata sesudah bingkai diskusi.';
assert.strictEqual(sandbox.__musengLastReply(TOK),
  'Balasan nyata sesudah bingkai diskusi.');
probe2 = JSON.parse(sandbox.__musengProbe(TOK));
assert.strictEqual(probe2.lastReplySource, 'body-tail');
documentStub.body.innerText =
  'halaman chat muse yang sudah login dan cukup panjang';
// Klasifikasi draf composer.
composer = fakeEl({ tag: 'TEXTAREA',
  value: '[Diskusi Tim My Muses — giliran 1] sisa' });
assert.strictEqual(JSON.parse(sandbox.__musengProbe(TOK))
  .composerDraftKind, 'discussion-leftover');
composer = fakeEl({ tag: 'TEXTAREA', value: 'draf saya' });
assert.strictEqual(JSON.parse(sandbox.__musengProbe(TOK))
  .composerDraftKind, 'user');
composer = fakeEl({ tag: 'TEXTAREA', value: '' });
assert.strictEqual(JSON.parse(sandbox.__musengProbe(TOK))
  .composerDraftKind, 'empty');
console.log('reply layered extraction + draft kind: OK');

composer = fakeEl({ tag: 'TEXTAREA', value: '' });
const probe = JSON.parse(sandbox.__musengProbe(TOK));
assert.strictEqual(probe.composer, true);
assert.strictEqual(probe.composerEmpty, true);
assert.strictEqual(probe.working, false);
assert.strictEqual(probe.needsAuth, false);
console.log('lastReply + probe: OK');

// --- v3.2.2: composer race guard + clear-if + automation pause ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'prompt diskusi persis',
                    parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const sendBtn3 = fakeEl({ text: 'Send', parent: container,
                          rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [sendBtn3];
assert.strictEqual(sandbox.__musengClickSend(TOK, 'prompt diskusi persis'), 'SENT');
assert.strictEqual(sendBtn3.clicked, true);

composer.value = 'prompt diskusi persis + ketikan pengguna';
sendBtn3.clicked = false;
assert.strictEqual(sandbox.__musengClickSend(TOK, 'prompt diskusi persis'),
                   'COMPOSER_CHANGED');
assert.strictEqual(sendBtn3.clicked, false);
console.log('clickSend exact-composer guard: OK');

composer.value = 'prompt diskusi persis';
assert.strictEqual(sandbox.__musengClearComposerIf(TOK, 'prompt diskusi persis'),
                   'CLEARED');
assert.strictEqual(composer.value, '');
composer.value = 'draf pengguna';
assert.strictEqual(sandbox.__musengClearComposerIf(TOK, 'prompt diskusi persis'),
                   'CHANGED');
assert.strictEqual(composer.value, 'draf pengguna');
console.log('clearComposerIf: OK');

assert.strictEqual(sandbox.__musengSetAutomationPaused(TOK, true), 'PAUSED');
assert.strictEqual(sandbox.__musengSetAutomationPaused(TOK, false), 'ACTIVE');
console.log('automation pause flag: OK');

// --- v3.2.3: token gate on native entry points (S3) ---
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container });
buttons = [];
assert.strictEqual(sandbox.__musengFillComposer('salah', 'halo'),
                   'UNAUTHORIZED');
assert.strictEqual(composer.value, '', 'unauthorized fill must not write');
assert.strictEqual(sandbox.__musengSendComposer('salah', 'halo'),
                   'UNAUTHORIZED');
assert.strictEqual(sandbox.__musengSetAutomationPaused('salah', true),
                   'UNAUTHORIZED');
assert.strictEqual(sandbox.__musengLastReply('salah'), '');
console.log('token gate: OK');

// --- v3.2.3: fill refuses to overwrite a draft, verifies result (H4) ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'draf pengguna', parent: container });
assert.strictEqual(sandbox.__musengFillComposer(TOK, 'prompt baru'),
                   'COMPOSER_BUSY');
assert.strictEqual(composer.value, 'draf pengguna');
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container });
assert.strictEqual(sandbox.__musengFillComposer(TOK, 'prompt baru'), 'OK');
assert.strictEqual(composer.value, 'prompt baru');
assert.strictEqual(sandbox.__musengFillComposer(TOK, 'prompt baru'), 'OK',
                   'same text refills fine');
console.log('fill busy/verify: OK');

// --- v3.2.3: search-like field is not the composer (H4) ---
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    attrs: { placeholder: 'Cari percakapan' } });
assert.strictEqual(sandbox.__musengFillComposer(TOK, 'halo'), 'NOT_FOUND');
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    attrs: { placeholder: 'Tulis pesan…' } });
assert.strictEqual(sandbox.__musengFillComposer(TOK, 'halo'), 'OK');
console.log('composer selection: OK');

// --- v3.2.3: scan runs while hidden, state posted (H3) ---
assert.strictEqual(documentStub.hidden, true);
assert(nativeMessages.some(m => m.token === TOK
       && JSON.parse(m.json).type === 'state'),
       'state must be posted even when document.hidden');
console.log('hidden scan: OK');

// --- v3.2.3: sensitive choice cues merge/push/deploy (S2) ---
assert.strictEqual(T.pickChoice(['Merge sekarang', 'Tunda dulu'],
                                'safe', true), -1);
assert.strictEqual(T.pickChoice(['Deploy sekarang', 'Batal'],
                                'aggressive', true), -1);
assert.strictEqual(T.pickChoice(['Upload file ini', 'Nanti saja'],
                                'safe', true), -1);
console.log('sensitive choice cues: OK');

// --- v3.2.3: Deny must share the approval card (S2/M4) ---
const cardA = fakeEl({ tag: 'DIV', text: 'Muse meminta izin Izinkan Tolak' });
const rowA = fakeEl({ tag: 'DIV', parent: cardA });
const allowBtn = fakeEl({ text: 'Izinkan', parent: rowA });
const denyBtn = fakeEl({ text: 'Tolak', parent: rowA });
assert.strictEqual(T.sameApprovalCard(allowBtn, denyBtn), true);
const farCard = fakeEl({ tag: 'DIV', text: 'kartu lain' });
let deep = farCard;
for (let i = 0; i < 6; i++) deep = fakeEl({ tag: 'DIV', parent: deep });
const farDeny = fakeEl({ text: 'Tolak', parent: deep });
assert.strictEqual(T.sameApprovalCard(allowBtn, farDeny), false);
console.log('same approval card: OK');


// --- v4.3.0 bukti HP Aja: kartu "Gunakan browser" ---
assert.strictEqual(T.classify('gunakan browser'), 'final');
assert.strictEqual(T.classify('use browser'), 'final');
assert.strictEqual(T.classify('jangan gunakan'), 'deny');
assert.strictEqual(T.classify('batal'), 'deny');
assert.strictEqual(T.classify('ya'), 'final');
assert.strictEqual(T.classify('ok'), 'final');
{
  const card = fakeEl({ tag: 'DIV',
    text: 'Perlu ditinjau: Gunakan browser yang sudah masuk untuk '
      + 'Aja acakasal? Gunakan browser Jangan gunakan' });
  const row = fakeEl({ tag: 'DIV', parent: card });
  const useBtn = fakeEl({ text: 'Gunakan browser', parent: row });
  const dontBtn = fakeEl({ text: 'Jangan gunakan', parent: row });
  buttons = [useBtn, dontBtn];
  T.resetApproveThrottle();
  assert.strictEqual(sandbox.__musengApproveOnce(TOK), 'approved',
    'Gunakan browser diklik dalam kartu Perlu ditinjau');
  assert.strictEqual(useBtn.clicked, true);
  assert.strictEqual(dontBtn.clicked, false,
    'penolakan tidak pernah diklik');
}
console.log('kartu Gunakan browser: OK');

// --- negatif: Ya/OK di luar kartu tidak diklik ---
{
  const plain = fakeEl({ tag: 'DIV', text: 'obrolan biasa saja' });
  const yaBtn = fakeEl({ text: 'Ya', parent: plain });
  const okBtn = fakeEl({ text: 'OK', parent: plain });
  buttons = [yaBtn, okBtn];
  T.resetApproveThrottle();
  assert.strictEqual(sandbox.__musengApproveOnce(TOK), 'none');
  assert.strictEqual(yaBtn.clicked, false);
  assert.strictEqual(okBtn.clicked, false);
}
console.log('Ya/OK luar kartu: OK');

// --- negatif: kartu sensitif tidak diklik ---
{
  const card = fakeEl({ tag: 'DIV',
    text: 'Perlu ditinjau: pembayaran checkout total harga. '
      + 'Gunakan browser Jangan gunakan' });
  const row = fakeEl({ tag: 'DIV', parent: card });
  const useBtn = fakeEl({ text: 'Gunakan browser', parent: row });
  const dontBtn = fakeEl({ text: 'Jangan gunakan', parent: row });
  buttons = [useBtn, dontBtn];
  T.resetApproveThrottle();
  assert.strictEqual(sandbox.__musengApproveOnce(TOK), 'sensitive');
  assert.strictEqual(useBtn.clicked, false);
  assert.strictEqual(dontBtn.clicked, false);
}
console.log('kartu sensitif dilewati: OK');

// --- blob registry: cap byte 25MB, tertua dibuang (v4.3.1) ---
const MB = 1024 * 1024;
T.rememberBlob('blob:https://muse.ai/abc', { size: 3, type: 'x/y' });
assert.strictEqual(T.blobRegistry['blob:https://muse.ai/abc'].size, 3);
// 3 x 10MB: total tidak boleh >25MB, yang tertua (abc + b1) terbuang.
T.rememberBlob('blob:b1', { size: 10 * MB, type: 'x/y' });
T.rememberBlob('blob:b2', { size: 10 * MB, type: 'x/y' });
T.rememberBlob('blob:b3', { size: 10 * MB, type: 'x/y' });
assert(T.blobRegistryBytes() <= 25 * MB,
  'registry bytes cap: ' + T.blobRegistryBytes());
assert.strictEqual(T.blobRegistry['blob:b1'], undefined,
  'entri tertua dibuang');
assert(T.blobRegistry['blob:b3'], 'entri terbaru ditahan');
// Blob tunggal >25MB tidak ditahan sama sekali.
T.rememberBlob('blob:raksasa', { size: 26 * MB, type: 'x/y' });
assert.strictEqual(T.blobRegistry['blob:raksasa'], undefined);
assert(T.blobRegistryBytes() <= 25 * MB);
// Ganti URL sama: byte tidak dihitung ganda.
const before = T.blobRegistryBytes();
T.rememberBlob('blob:b3', { size: 10 * MB, type: 'x/y' });
assert.strictEqual(T.blobRegistryBytes(), before);
// Cap jumlah tetap 8.
for (let i = 0; i < 12; i++) {
  T.rememberBlob('blob:kecil' + i, { size: 1, type: 'x/y' });
}
assert(T.blobRegistryOrder().length <= 8, 'registry count cap');
console.log('blobRegistry cap byte+jumlah: OK');

// --- v1 scan hemat parked: konstanta timing ---
assert.strictEqual(T.PARKED_HEARTBEAT_MS, 15000);
assert.strictEqual(T.PARKED_OBSERVER_MS, 1000);
assert.strictEqual(T.VISIBLE_LOOP_MS, 1500);
assert.strictEqual(T.VISIBLE_OBSERVER_MS, 350);
assert.strictEqual(T.loopDelayMs(true, true), 15000, 'parked+hidden');
assert.strictEqual(T.loopDelayMs(true, false), 15000, 'parked menang');
assert.strictEqual(T.observerDelayMs(true, true), 1000);
assert.strictEqual(T.observerDelayMs(true, false), 1000);
assert.strictEqual(T.loopDelayMs(false, false), 1500, 'terlihat');
assert.strictEqual(T.observerDelayMs(false, false), 350, 'terlihat');
assert.strictEqual(T.loopDelayMs(false, true), 6000, 'hidden lama');
assert.strictEqual(T.observerDelayMs(false, true), 6000, 'hidden lama');
// Pembacaan teks body hanya fallback balasan diskusi +
// extractTranscript — jalur scan/auth tidak membacanya sama sekali.
assert.strictEqual(
  (bridgeSrc.match(/document\.body\.innerText/g) || []).length, 2);
console.log('konstanta timing parked/terlihat/hidden: OK');

// Harness bridge segar dengan timer palsu + penghitung akses
// body innerText, untuk membuktikan perilaku parked/terlihat
// tanpa menunggu waktu nyata.
function loadBridge(state) {
  let bodyInnerTextReads = 0;
  const timers = [];
  let nextTimerId = 1;
  let observerCb = null;
  const messages = [];
  const doc = {
    hidden: !!state.hidden,
    readyState: 'complete',
    body: {},
    querySelector(sel) {
      if (sel.includes('Stop')) return null;
      if (sel.includes('password')) return state.loginEl || null;
      if (sel.includes('textarea')) return state.composer || null;
      return null;
    },
    querySelectorAll(sel) {
      if (sel.includes('textarea')) {
        return state.composer ? [state.composer] : [];
      }
      if (sel.includes('data-message-author-role="assistant"')) return [];
      if (sel.includes('.markdown')) return [];
      if (sel.includes('button')) return state.buttons || [];
      return [];
    },
    addEventListener() {},
    execCommand() { return false; },
  };
  Object.defineProperty(doc.body, 'innerText', {
    get() {
      bodyInnerTextReads++;
      return 'teks body halaman chat yang panjang sekali';
    },
  });
  const sb = {
    console,
    setTimeout(fn, delay) {
      const id = nextTimerId++;
      timers.push({ id, fn, delay: delay || 0,
                    cleared: false, fired: false });
      return id;
    },
    clearTimeout(id) {
      const t = timers.find(x => x.id === id);
      if (t) t.cleared = true;
    },
    document: doc,
    location: { href: 'https://muse.ai/' },
    MutationObserver: class {
      constructor(cb) { observerCb = cb; }
      observe() {}
    },
    Event: FakeEvent,
    InputEvent: FakeEvent,
    PointerEvent: FakeEvent,
    MouseEvent: FakeEvent,
    KeyboardEvent: FakeEvent,
    HTMLTextAreaElement: function () {},
    HTMLInputElement: function () {},
    innerWidth: 400,
    innerHeight: 800,
    getComputedStyle() {
      return { display: 'block', visibility: 'visible', opacity: '1' };
    },
  };
  sb.window = sb;
  sb.globalThis = sb;
  sb.MusengBridge = {
    postMessage(token, json) { messages.push({ token, json }); },
    getConfig() {
      return JSON.stringify({ autoApprove: !!state.autoApprove,
        mode: 'once', guardSensitive: true,
        autoChoice: state.autoChoice || 'off',
        autoContinue: false, autoRetry: false,
        parked: !!state.parked });
    },
  };
  vm.createContext(sb);
  vm.runInContext(bridgeSrc, sb);
  const pending = () => timers.filter(t => !t.cleared && !t.fired);
  return {
    sb, doc, state, messages,
    T: sb.__musengTest,
    observer() { if (observerCb) observerCb(); },
    bodyReads: () => bodyInnerTextReads,
    pendingDelays: () => pending().map(t => t.delay)
      .sort((a, b) => a - b),
    fireDelay(delay) {
      const t = pending().find(x => x.delay === delay);
      assert(t, 'timer pending ' + delay + 'ms harus ada, pending='
        + pending().map(x => x.delay).join(','));
      t.fired = true;
      t.fn();
    },
    lastState() {
      const states = messages.map(m => JSON.parse(m.json))
        .filter(m => m.type === 'state');
      return states.length ? states[states.length - 1].data : null;
    },
  };
}

// --- parked: heartbeat 15s, coalesce, auto-approve via observer ---
{
  const box = fakeEl({ tag: 'DIV' });
  const state = { parked: true, hidden: true, autoApprove: true,
    buttons: [],
    composer: fakeEl({ tag: 'TEXTAREA', value: '', parent: box,
      rect: { left: 0, top: 500, width: 300, height: 50 } }) };
  const h = loadBridge(state);
  assert.strictEqual(h.T.isParked(), true, 'parked dari getConfig');
  // Heartbeat 15s + scan awal 600ms; scheduleScan(1600) ter-coalesce.
  assert.deepStrictEqual(h.pendingDelays(), [600, 15000]);
  assert.strictEqual(h.bodyReads(), 0,
    'scan parked tidak membaca body innerText');
  h.fireDelay(600);
  assert.deepStrictEqual(h.pendingDelays(), [15000]);
  assert.strictEqual(h.bodyReads(), 0);

  // Coalesce requestScan: yang lebih lambat dibuang, yang lebih
  // cepat memajukan; tidak pernah lebih dari satu scan menunggu.
  assert.strictEqual(h.T.requestScan(5000), true);
  assert.strictEqual(h.T.requestScan(6000), false);
  assert.strictEqual(h.T.requestScan(7000), false);
  assert.deepStrictEqual(h.pendingDelays(), [5000, 15000]);
  assert.strictEqual(h.T.requestScan(100), true);
  assert.deepStrictEqual(h.pendingDelays(), [100, 15000]);
  assert.strictEqual(h.T.requestScan(200), false);
  assert.strictEqual(h.T.hasPendingScan(), true);
  h.fireDelay(100);
  assert.strictEqual(h.T.hasPendingScan(), false);
  assert.deepStrictEqual(h.pendingDelays(), [15000]);
  assert.strictEqual(h.bodyReads(), 0);
  console.log('parked heartbeat 15s + coalesce requestScan: OK');

  // Auto-approve parked tetap jalan lewat observer debounce 1s.
  const card = fakeEl({ tag: 'DIV',
    text: 'Perlu ditinjau: Gunakan browser yang sudah masuk? '
      + 'Gunakan browser Jangan gunakan' });
  const row = fakeEl({ tag: 'DIV', parent: card });
  const useBtn = fakeEl({ text: 'Gunakan browser', parent: row });
  const dontBtn = fakeEl({ text: 'Jangan gunakan', parent: row });
  state.buttons = [useBtn, dontBtn];
  h.observer(); h.observer(); h.observer();
  assert.deepStrictEqual(h.pendingDelays(), [1000, 15000],
    'observer parked 1s dan ter-coalesce jadi satu');
  assert.strictEqual(useBtn.clicked, false,
    'belum diklik sebelum debounce 1s habis');
  h.fireDelay(1000);
  assert.strictEqual(useBtn.clicked, true,
    'auto-approve parked jalan lewat observer');
  assert.strictEqual(dontBtn.clicked, false);
  assert.strictEqual(h.bodyReads(), 0);
  console.log('auto-approve parked via observer 1s: OK');

  // Heartbeat berikutnya tetap 15s, tetap tanpa body innerText.
  h.fireDelay(15000);
  assert.deepStrictEqual(h.pendingDelays(), [15000]);
  assert.strictEqual(h.bodyReads(), 0);

  // Unpark: scan observer mempelajari config baru dan heartbeat
  // langsung kembali ke loop terlihat 1,5s (tidak menunggu 15s).
  state.parked = false;
  h.doc.hidden = false;
  h.observer();
  assert.deepStrictEqual(h.pendingDelays(), [1000, 15000]);
  h.fireDelay(1000);
  assert.strictEqual(h.T.isParked(), false);
  assert.deepStrictEqual(h.pendingDelays(), [1500],
    'unpark memulihkan loop terlihat 1,5s');
  assert.strictEqual(h.bodyReads(), 0);
  console.log('unpark memulihkan heartbeat terlihat: OK');
}

// --- parked: auto-choice tetap jalan lewat observer 1s ---
{
  const wrap = fakeEl({ tag: 'DIV', text: 'Pilih langkah berikutnya' });
  const state = { parked: true, hidden: true, autoChoice: 'safe',
    buttons: [],
    composer: fakeEl({ tag: 'TEXTAREA', value: '', parent: wrap,
      rect: { left: 0, top: 720, width: 300, height: 50 } }) };
  const h = loadBridge(state);
  h.fireDelay(600);
  const proceed = fakeEl({ text: 'Lanjutkan sekarang', parent: wrap,
    rect: { left: 20, top: 600, bottom: 648, width: 360, height: 48 } });
  const defer = fakeEl({ text: 'Nanti saja', parent: wrap,
    rect: { left: 20, top: 660, bottom: 708, width: 360, height: 48 } });
  state.buttons = [proceed, defer];
  h.observer(); h.observer();
  assert.deepStrictEqual(h.pendingDelays(), [1000, 15000]);
  assert.strictEqual(proceed.clicked, false);
  h.fireDelay(1000);
  assert.strictEqual(proceed.clicked, true,
    'auto-choice parked jalan lewat observer');
  assert.strictEqual(defer.clicked, false);
  assert.strictEqual(h.bodyReads(), 0);
  console.log('auto-choice parked via observer 1s: OK');
}

// --- terlihat: observer 350ms + loop 1,5s seperti sebelumnya ---
{
  const state = { parked: false, hidden: false, buttons: [],
    composer: fakeEl({ tag: 'TEXTAREA', value: '' }) };
  const h = loadBridge(state);
  assert.strictEqual(h.T.isParked(), false);
  assert.deepStrictEqual(h.pendingDelays(), [600, 1500]);
  assert.strictEqual(h.bodyReads(), 0);
  h.fireDelay(600);
  h.observer(); h.observer();
  assert.deepStrictEqual(h.pendingDelays(), [350, 1500],
    'observer terlihat tetap 350ms, ter-coalesce');
  h.fireDelay(350);
  h.fireDelay(1500);
  assert.deepStrictEqual(h.pendingDelays(), [1500],
    'loop terlihat tetap 1,5s');
  // Park dari terlihat: heartbeat langsung melambat ke 15s.
  state.parked = true;
  h.observer();
  assert.deepStrictEqual(h.pendingDelays(), [350, 1500]);
  h.fireDelay(350);
  assert.strictEqual(h.T.isParked(), true);
  assert.deepStrictEqual(h.pendingDelays(), [15000],
    'park langsung memperlambat heartbeat ke 15s');
  assert.strictEqual(h.bodyReads(), 0);
  console.log('jalur terlihat 350ms/1,5s + transisi park: OK');
}

// --- auth struktural: login/password/form, tanpa body innerText ---
{
  const state = { parked: true, hidden: true, buttons: [],
    composer: null, loginEl: null };
  const h = loadBridge(state);
  assert.strictEqual(h.lastState().authState, 'unknown',
    'tanpa cue login maupun composer = unknown');
  assert.strictEqual(h.bodyReads(), 0);
  // Elemen password/login muncul, composer tidak ada: logged_out.
  state.loginEl = fakeEl({ tag: 'INPUT', attrs: { type: 'password' } });
  h.T.scan();
  assert.strictEqual(h.lastState().authState, 'logged_out');
  assert.strictEqual(
    JSON.parse(h.sb.__musengProbe(TOK)).needsAuth, true);
  assert.strictEqual(h.bodyReads(), 0,
    'deteksi auth tidak membaca body innerText');
  // Password + composer (dialog ganti kata sandi di atas chat):
  // cue sesi masuk menang, tetap authenticated.
  state.composer = fakeEl({ tag: 'TEXTAREA', value: '' });
  h.T.scan();
  assert.strictEqual(h.lastState().authState, 'authenticated');
  assert.strictEqual(
    JSON.parse(h.sb.__musengProbe(TOK)).needsAuth, false);
  state.loginEl = null;
  state.composer = null;
  h.T.scan();
  assert.strictEqual(h.lastState().authState, 'unknown');
  assert.strictEqual(h.bodyReads(), 0);
  console.log('auth struktural tanpa body innerText: OK');
}

console.log('ALL BRIDGE TESTS PASSED');
process.exit(0);
