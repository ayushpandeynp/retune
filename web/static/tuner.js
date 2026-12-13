const NOTE_NAMES = ["C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"];

// Strings low to high, as MIDI note numbers.
const TUNINGS = {
  "E Standard": [40, 45, 50, 55, 59, 64],
  "E♭ Standard": [39, 44, 49, 54, 58, 63],
  "D Standard": [38, 43, 48, 53, 57, 62],
  "Drop D": [38, 45, 50, 55, 59, 64],
  "Drop C♯": [37, 44, 49, 54, 58, 63],
  "Drop C": [36, 43, 48, 53, 57, 62],
  "Open G": [38, 43, 50, 55, 59, 62],
  "DADGAD": [38, 45, 50, 55, 57, 62],
};

// Headstock geometry on its 350x330 grid. String indexes run low to high:
// left column bottom-up (0-2), right column top-down (3-5).
const PEGS = [[58, 240], [58, 160], [58, 80], [292, 80], [292, 160], [292, 240]];
const POSTS = [[138, 240], [138, 160], [138, 80], [212, 80], [212, 160], [212, 240]];
const NUT_X = [140, 154, 168, 182, 196, 210];
const IDLE_MS = 1500;
// With browser voice processing off the mic signal is quiet; keep this low so a guitar still registers.
const SILENCE_RMS = 0.002;
const SVG_NS = "http://www.w3.org/2000/svg";

const $ = (id) => document.getElementById(id);
const state = {
  a4: 440,
  tuning: "E Standard",
  locked: null,
  tuned: new Set(),
  tab: "tune",
  audio: null,
  history: [],
  lastPitchAt: 0,
  result: null,
};

const midiToFreq = (midi) => state.a4 * Math.pow(2, (midi - 69) / 12);
const centsBetween = (f, ref) => 1200 * Math.log2(f / ref);

function svg(tag, attrs, parent) {
  const el = document.createElementNS(SVG_NS, tag);
  for (const [k, v] of Object.entries(attrs)) el.setAttribute(k, v);
  if (parent) parent.appendChild(el);
  return el;
}

// Pitch class of a string; the top string is lower-case when it shares a name with the bottom one.
function label(i) {
  const s = TUNINGS[state.tuning];
  const name = NOTE_NAMES[s[i] % 12];
  return i === 5 && s[5] % 12 === s[0] % 12 ? name.toLowerCase() : name;
}

function loadPrefs() {
  try {
    const p = JSON.parse(localStorage.getItem("retune-prefs") || "{}");
    if (p.a4) state.a4 = p.a4;
    if (p.tuning in TUNINGS) state.tuning = p.tuning;
  } catch {}
}
function savePrefs() {
  try { localStorage.setItem("retune-prefs", JSON.stringify({ a4: state.a4, tuning: state.tuning })); } catch {}
}

// ---------- Tune tab ----------

function setTint(name) {
  const app = $("app");
  app.classList.remove("tint-idle", "tint-good", "tint-warn", "tint-bad");
  app.classList.add("tint-" + name);
}

function buildDial() {
  const g = $("ticks");
  for (let i = -5; i <= 5; i++) {
    const t = (i * 18 * Math.PI) / 180;
    svg("line", {
      x1: 175 + 138 * Math.sin(t), y1: 180 - 138 * Math.cos(t),
      x2: 175 + 150 * Math.sin(t), y2: 180 - 150 * Math.cos(t),
    }, g);
  }
}

function buildHeadstock() {
  const strings = $("hs-strings");
  const pegs = $("hs-pegs");
  for (let i = 0; i < 6; i++) {
    const [px, py] = PEGS[i];
    const left = px < 175;
    svg("line", { x1: left ? 86 : 238, y1: py, x2: left ? 112 : 264, y2: py, class: "hs-shaft" }, strings);
    svg("line", { x1: POSTS[i][0], y1: POSTS[i][1], x2: NUT_X[i], y2: 314, class: "hs-string", id: "string-" + i }, strings);
    svg("circle", { cx: POSTS[i][0], cy: POSTS[i][1], r: 5, class: "hs-post" }, strings);

    const peg = svg("g", { class: "peg", id: "peg-" + i, role: "button", tabindex: "0" }, pegs);
    svg("circle", { cx: px, cy: py, r: 33, class: "lock" }, peg);
    svg("circle", { cx: px, cy: py, r: 28, class: "face" }, peg);
    svg("text", { x: px, y: py + 7, class: "name" }, peg);
    svg("text", { x: px, y: py + 46, class: "freq" }, peg);
    peg.addEventListener("click", () => onPeg(i));
    peg.addEventListener("keydown", (e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onPeg(i); } });
  }
}

function renderStrings() {
  const strings = TUNINGS[state.tuning];
  for (let i = 0; i < 6; i++) {
    const peg = $("peg-" + i);
    peg.querySelector(".name").textContent = label(i);
    peg.querySelector(".freq").textContent = midiToFreq(strings[i]).toFixed(1);
    peg.setAttribute("aria-label", `${label(i)} ${midiToFreq(strings[i]).toFixed(1)} Hz`);
    peg.classList.toggle("locked", i === state.locked);
    peg.classList.toggle("tuned", state.tuned.has(i));
  }
}

function highlight(idx) {
  for (let i = 0; i < 6; i++) {
    $("peg-" + i).classList.toggle("active", i === idx);
    $("string-" + i).classList.toggle("on", i === idx);
  }
}

function onPeg(i) {
  state.locked = state.locked === i ? null : i;
  state.history = [];
  if (state.locked !== null) playTone(midiToFreq(TUNINGS[state.tuning][i]));
  renderStrings();
}

function setA4(v) {
  v = Math.min(466, Math.max(415, Number(v) || 440));
  state.a4 = Math.round(v * 10) / 10;
  $("a4").value = state.a4.toFixed(1);
  state.tuned.clear();
  savePrefs();
  renderStrings();
}

function initControls() {
  const sel = $("tuning");
  Object.keys(TUNINGS).forEach((name) => sel.add(new Option(name, name)));
  sel.value = state.tuning;
  sel.onchange = () => {
    state.tuning = sel.value;
    state.locked = null;
    state.tuned.clear();
    savePrefs();
    renderStrings();
  };
  $("a4").value = state.a4.toFixed(1);
  $("a4").onchange = (e) => setA4(e.target.value);
  $("a4").onkeydown = (e) => { if (e.key === "Enter") e.target.blur(); };
  $("mic-start").onclick = startTuner;
  document.querySelectorAll(".tabs button").forEach((b) => (b.onclick = () => selectTab(b.dataset.tab)));
  $("song-form").onsubmit = analyzeSong;
  $("apply").onclick = () => {
    if (!state.result) return;
    setA4(state.result.a4);
    selectTab("tune");
  };
}

function selectTab(tab) {
  state.tab = tab;
  $("tune").hidden = tab !== "tune";
  $("song").hidden = tab !== "song";
  $("app").classList.toggle("on-song", tab === "song");
  document.querySelectorAll(".tabs button").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
  history.replaceState(null, "", tab === "song" ? "#song" : location.pathname);
  if (tab === "tune") {
    showIdle();
    autoStartTuner();
  } else {
    stopTuner();
  }
}

// ---------- reference tone ----------

let toneCtx;
function playTone(freq) {
  toneCtx = toneCtx || new AudioContext();
  const now = toneCtx.currentTime;
  const out = toneCtx.createGain();
  out.gain.setValueAtTime(0.0001, now);
  out.gain.exponentialRampToValueAtTime(0.35, now + 0.01);
  out.gain.exponentialRampToValueAtTime(0.0001, now + 2.5);
  out.connect(toneCtx.destination);
  // A few decaying harmonics so low strings are audible on laptop speakers.
  [1, 2, 3, 4].forEach((h, i) => {
    const osc = toneCtx.createOscillator();
    const g = toneCtx.createGain();
    osc.frequency.value = freq * h;
    g.gain.value = [1, 0.5, 0.3, 0.15][i];
    osc.connect(g).connect(out);
    osc.start(now);
    osc.stop(now + 2.6);
  });
}

// ---------- pitch detection (YIN) ----------

function yin(buf, sr) {
  const maxTau = Math.floor(sr / 60);
  const minTau = Math.floor(sr / 1200);
  const W = buf.length - maxTau;
  const d = new Float32Array(maxTau + 1);
  for (let tau = 1; tau <= maxTau; tau++) {
    let sum = 0;
    for (let i = 0; i < W; i++) {
      const diff = buf[i] - buf[i + tau];
      sum += diff * diff;
    }
    d[tau] = sum;
  }
  // Cumulative mean normalized difference.
  let running = 0;
  d[0] = 1;
  for (let tau = 1; tau <= maxTau; tau++) {
    running += d[tau];
    d[tau] = running ? (d[tau] * tau) / running : 1;
  }
  let tau = -1;
  for (let t = minTau; t <= maxTau; t++) {
    if (d[t] < 0.12) {
      while (t + 1 <= maxTau && d[t + 1] < d[t]) t++;
      tau = t;
      break;
    }
  }
  if (tau < 0) return null;
  // Parabolic interpolation for sub-sample accuracy.
  const a = d[tau - 1], b = d[tau], c = tau + 1 <= maxTau ? d[tau + 1] : b;
  const shift = (a - c) / (2 * (a - 2 * b + c)) || 0;
  return sr / (tau + shift);
}

// Start listening as soon as the Tune tab opens; the mic button only appears if that fails.
function autoStartTuner() {
  if (!state.audio) startTuner();
}

async function startTuner() {
  if (state.audio) return;
  $("mic-start").hidden = true;
  try {
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false },
    });
    if (state.tab !== "tune") { stream.getTracks().forEach((t) => t.stop()); return; }
    const ctx = new AudioContext();
    const analyser = ctx.createAnalyser();
    analyser.fftSize = 4096;
    ctx.createMediaStreamSource(stream).connect(analyser);
    state.audio = { stream, ctx, analyser, buf: new Float32Array(analyser.fftSize) };
    state.lastPitchAt = 0;
    // Browsers keep audio suspended until the first interaction with the page.
    if (ctx.state === "suspended") {
      const resume = () => ctx.resume();
      document.addEventListener("pointerdown", resume, { once: true });
      document.addEventListener("keydown", resume, { once: true });
    }
    $("app").classList.add("listening");
    loop();
  } catch {
    $("mic-start").hidden = false;
  }
}

function stopTuner() {
  if (!state.audio) return;
  state.audio.stream.getTracks().forEach((t) => t.stop());
  state.audio.ctx.close();
  state.audio = null;
  $("app").classList.remove("listening");
  showIdle();
}

function loop() {
  if (!state.audio) return;
  const { analyser, buf, ctx } = state.audio;
  analyser.getFloatTimeDomainData(buf);
  let rms = 0;
  for (let i = 0; i < buf.length; i++) rms += buf[i] * buf[i];
  rms = Math.sqrt(rms / buf.length);

  const f = rms > SILENCE_RMS ? yin(buf, ctx.sampleRate) : null;
  const level = Math.max(0, Math.min(1, (20 * Math.log10(rms + 1e-9) + 66) / 40));
  $("idle-mic").style.opacity = 0.35 + 0.65 * level;
  const now = performance.now();
  if (f && f > 60 && f < 1200) {
    state.lastPitchAt = now;
    state.history.push(f);
    if (state.history.length > 5) state.history.shift();
    const sorted = [...state.history].sort((a, b) => a - b);
    show(sorted[Math.floor(sorted.length / 2)]);
  } else {
    if (!f) state.history = [];
    if (state.lastPitchAt && now - state.lastPitchAt > IDLE_MS) {
      state.lastPitchAt = 0;
      showIdle();
    }
  }
  requestAnimationFrame(loop);
}

function showIdle() {
  setTint("idle");
  $("note").textContent = "–";
  $("cents").textContent = "";
  $("pointer").setAttribute("visibility", "hidden");
  highlight(null);
}

function show(freq) {
  const strings = TUNINGS[state.tuning];
  let idx = state.locked;
  if (idx === null) {
    // Auto mode: snap to the nearest string in the current tuning.
    let best = Infinity;
    strings.forEach((m, i) => {
      const c = Math.abs(centsBetween(freq, midiToFreq(m)));
      if (c < best) { best = c; idx = i; }
    });
  }
  const cents = centsBetween(freq, midiToFreq(strings[idx]));
  const abs = Math.abs(cents);
  setTint(abs < 3 ? "good" : abs < 10 ? "warn" : "bad");

  const t = (Math.max(-50, Math.min(50, cents)) * 1.8 * Math.PI) / 180;
  const p = $("pointer");
  p.setAttribute("x1", 175 + 100 * Math.sin(t));
  p.setAttribute("y1", 180 - 100 * Math.cos(t));
  p.setAttribute("x2", 175 + 140 * Math.sin(t));
  p.setAttribute("y2", 180 - 140 * Math.cos(t));
  p.setAttribute("visibility", "visible");

  const rounded = Math.round(abs);
  const txt = (cents >= 0.5 ? "+" : cents <= -0.5 ? "−" : "") + rounded + "¢";
  $("note").textContent = label(idx);
  $("cents").textContent = abs < 3 ? "✓ " + txt : txt;
  highlight(idx);
  if (abs < 3 && !state.tuned.has(idx)) {
    state.tuned.add(idx);
    renderStrings();
  }
}

// ---------- Song tab ----------

function resetResult() {
  state.result = null;
  $("song-a4").textContent = "–";
  $("song-cents").textContent = "";
  $("song-title").textContent = "";
  $("bars").dataset.level = "0";
  $("hist").innerHTML = "";
  $("apply").disabled = true;
  $("ring").classList.remove("done");
}

function showResult(r) {
  state.result = r;
  $("song-title").textContent = r.title;
  $("song-a4").textContent = r.a4.toFixed(1);
  $("song-cents").textContent = `${r.cents > 0 ? "+" : ""}${Math.round(r.cents)}¢`;
  $("bars").dataset.level = r.confidence > 0.4 ? "3" : r.confidence > 0.2 ? "2" : "1";
  const w = 100 / r.histogram.length;
  $("hist").innerHTML =
    r.histogram.map((h, i) =>
      `<rect x="${i * w + 0.25}" y="${24 - Math.max(0.06, h) * 24}" width="${w - 0.5}" height="${Math.max(0.06, h) * 24}"/>`
    ).join("") + `<line x1="50" x2="50" y1="0" y2="24"/>`;
  $("apply").disabled = false;
  $("ring").classList.add("done");
}

async function analyzeSong(e) {
  e.preventDefault();
  const url = $("url").value.trim();
  if (!url) return;
  const ring = $("ring");
  resetResult();
  $("error").textContent = "";
  ring.classList.add("busy");
  ring.disabled = true;
  try {
    const res = await fetch("/api/analyze", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ url }),
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.detail || res.statusText);
    showResult(data);
  } catch (err) {
    $("error").textContent = err.message;
  } finally {
    ring.classList.remove("busy");
    ring.disabled = false;
  }
}

loadPrefs();
buildDial();
buildHeadstock();
initControls();
renderStrings();
resetResult();
selectTab(location.hash === "#song" ? "song" : "tune");
