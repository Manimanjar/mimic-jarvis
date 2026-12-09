/* ================= rendering ================= */
function renderList() {
  const list = Object.values(CONTACTS);
  $("#chatList").innerHTML = list.map(c => {
    const last = c.messages[c.messages.length - 1] || { t: "say hi", f: "them" };
    const prefix = last.f === "me" ? "Tu: " : "";
    return `<button class="chatrow" data-id="${c.id}">
      <div class="avatar" style="background:${c.av}">${c.init}</div>
      <div class="rowmain">
        <div class="rowtop"><strong>${c.name}</strong><span class="rowtime">${last.ts || ""}</span></div>
        <div class="rowsub">${last.ai ? '<span class="aiSpark">✳</span>' : ""}${c.app ? `<span class="srcpill">${esc(c.app)}</span>` : ""}${prefix}${esc(last.t)}</div>
      </div>
      ${c.unread ? `<span class="badge">${c.unread}</span>` : ""}
    </button>`;
  }).join("");
}

function renderChat() {
  const c = CONTACTS[S.active];
  if (!c) return;
  $("#chatName").textContent = c.name;
  $("#chatStatus").textContent = c.auto
    ? "Mimic · " + (c.app || "Chat") + " · " + (c.mode === "assist" ? "assist draft" : "direct reply")
    : c.online;
  const av = $("#chatAvatar");
  av.textContent = c.init; av.style.background = c.av;
  const ab = $("#chatAuto");
  ab.textContent = c.auto ? "Mimic on" : "Mimic off";
  ab.classList.toggle("off", !c.auto);

  let h = '<div class="daychip">today</div>';
  for (const m of c.messages) {
    if (m.f === "sys") { h += `<div class="sysline">${esc(m.t)}</div>`; continue; }
    const spark = m.ai ? '<span class="spark">✳</span>' : "";
    const mark = (m.ai && S.settings.disclosure) ? '<span class="aimark">(ai)</span>' : "";
    h += `<div class="msg ${m.f === "them" ? "them" : "me"}">${spark}${esc(m.t)}${mark}</div>`;
  }
  if (c.typing) {
    h += `<div class="msg me typing"><span class="spark">✳</span><span class="dots"><i></i><i></i><i></i></span></div>`;
  }
  const box = $("#messages");
  box.innerHTML = h;
  requestAnimationFrame(() => { box.scrollTop = box.scrollHeight; });
}

function renderSheet() {
  const on = Object.values(CONTACTS).filter(c => c.auto).length;
  $("#autoSwitch").checked = !!(S.settings.auto && !S.paused);
  $("#autoSub").textContent = S.settings.auto && !S.paused ? "full auto · desi style" : "paused · tu hi boss";
  $("#sheetStatus").textContent = !S.settings.auto || S.paused
    ? "paused"
    : `running on ${on} chat${on === 1 ? "" : "s"}`;
  $("#statChats").textContent = on;
  $("#statReplies").textContent = S.replies;
  $("#statTime").textContent = S.delayN ? (S.delaySum / S.delayN).toFixed(1) + "s" : "—";

  $("#contactToggles").innerHTML = Object.values(CONTACTS).map(c => `
    <div class="ctoggle">
      <div class="avatar" style="background:${c.av}">${c.init}</div>
      <div class="cname"><b>${c.name}</b><span>${c.tag}${c.auto ? "" : " · stepped back"}</span></div>
      <label class="switch"><input type="checkbox" data-ct="${c.id}" ${c.auto ? "checked" : ""}><span></span></label>
    </div>`).join("");

  $("#activity").innerHTML = S.log.length
    ? S.log.map(l => `<div class="actrow ${l.warn ? "warn" : ""}"><span class="at">${l.t}</span><span class="dotmini"></span><span>${esc(l.text)}</span></div>`).join("")
    : '<div class="empty">nothing yet — it\'s thinking about it</div>';

  const pill = $("#autoPill");
  const live = S.settings.auto && !S.paused;
  pill.textContent = live ? "auto · on" : "auto · off";
  pill.classList.toggle("off", !live);
}

function updateBubble() {
  const unread = Object.values(CONTACTS).reduce((a, c) => a + (c.unread || 0), 0);
  const busy = Object.values(CONTACTS).some(c => c.typing);
  const b = $("#bubble");
  b.classList.toggle("busy", busy);
  const badge = $("#bubbleCount");
  badge.textContent = unread;
  badge.classList.toggle("on", unread > 0);
}

function logAct(c, text, warn) {
  S.log.unshift({ t: nowT(), text: `${c.name} · ${text}`, warn: !!warn });
  S.log = S.log.slice(0, 7);
  renderSheet();
  updateBubble();
}

/* ================= navigation ================= */
function openChat(id) {
  S.active = id;
  S.view = "chat";
  const c = CONTACTS[id];
  if (c) c.unread = 0;
  $("#listView").classList.add("pushed");
  $("#chatView").classList.add("show");
  renderList(); renderChat(); renderSheet(); updateBubble();
}
function closeChat() {
  S.view = "list"; S.active = null;
  $("#chatView").classList.remove("show");
  $("#listView").classList.remove("pushed");
  renderList(); renderSheet();
}

let sheetOpen = false;
function openSheet() {
  sheetOpen = true;
  $("#sheet").classList.add("open");
  $("#scrim").classList.add("on");
  renderSheet();
}
function closeSheet() {
  sheetOpen = false;
  $("#sheet").classList.remove("open");
  $("#scrim").classList.remove("on");
}

/* ================= toasts ================= */
function toast(c, text) {
  const el = document.createElement("div");
  el.className = "toast";
  el.innerHTML = `<span class="tavatar" style="background:${c.av}">${c.init}</span>
    <div class="tbody"><b>${c.name}</b><span>${esc(text)}</span></div>`;
  el.addEventListener("click", () => { el.remove(); openChat(c.id); });
  const box = $("#toasts");
  box.appendChild(el);
  while (box.children.length > 3) box.removeChild(box.firstChild);
  setTimeout(() => { el.classList.add("out"); setTimeout(() => el.remove(), 280); }, 4200);
}

/* ================= engine ================= */
const onHold = c => c.holdUntil && Date.now() < c.holdUntil;
const isSensitive = text => SENSITIVE.some(k => text.toLowerCase().includes(k));
const inQuietHours = () => { const h = new Date().getHours(); return h >= 23 || h < 8; };

function incoming(c, text) {
  c.messages.push({ f: "them", t: text, ts: nowT() });
  const live = S.active === c.id && S.view === "chat";
  if (live) c.unread = 0;
  else { c.unread = (c.unread || 0) + 1; toast(c, text); }

  const familyBlocked = S.settings.family && c.family;
  if (S.settings.sensitive && isSensitive(text)) handoff(c);
  else if (familyBlocked) logAct(c, "left it for you · family rule", true);
  else if (c.auto && S.settings.auto && !S.paused && !onHold(c)) planReply(c);

  renderList();
  if (live) renderChat();
  updateBubble();
}

function handoff(c) {
  c.auto = false; c.typing = false;
  clearTimeout(c.tm);
  c.messages.push({ f: "sys", t: "⚠ Mimic stepped back — this one needs you." });
  logAct(c, "stepped back · serious topic", true);
  const b = $("#bubble");
  b.classList.add("alert");
  setTimeout(() => b.classList.remove("alert"), 9000);
  toast(c, "Mimic stepped back — this one needs you");
  renderList(); renderChat(); renderSheet(); updateBubble();
}

function planReply(c) {
  if (!S.settings.auto || S.paused || !c.auto || onHold(c)) return;
  if (S.settings.family && c.family) return;
  if (S.settings.quiet && inQuietHours()) return;
  const last = c.messages[c.messages.length - 1];
  if (!last || last.f !== "them") return;

  const parts = compose(last.t, c);
  const chars = parts.join(" ").length;
  const delay = Math.min(6800, 1100 + chars * 42 * rnd(0.75, 1.3));

  c.typing = true;
  if (S.active === c.id) renderChat();
  updateBubble();

  clearTimeout(c.tm);
  c.tm = setTimeout(() => {
    c.typing = false;
    if (!S.settings.auto || S.paused || !c.auto || onHold(c)) {
      if (S.active === c.id) renderChat();
      updateBubble();
      return;
    }
    const apprReason = needsApproval(c, last.t, parts);
    if (apprReason) {
      c.typing = false;
      queueApproval(c, parts, apprReason);
      if (S.active === c.id) renderChat();
      updateBubble();
      return;
    }
    if (chance(9)) { // humans leave people on read sometimes
      logAct(c, "read it, said nothing");
      if (S.active === c.id) renderChat();
      updateBubble();
      return;
    }
    S.replies++; S.delaySum += delay / 1000; S.delayN++;
    logAct(c, `replied in ${(delay / 1000).toFixed(1)}s`);
    sendParts(c, parts);
  }, delay);
}

function sendParts(c, parts) {
  let i = 0;
  const put = () => {
    c.messages.push({ f: "me", ai: true, t: parts[i], ts: nowT() });
    if (S.active === c.id) { c.unread = 0; renderChat(); }
    renderList();
    i++;
    if (i < parts.length) {
      c.typing = true;
      if (S.active === c.id) renderChat();
      setTimeout(() => { c.typing = false; put(); }, rnd(550, 950));
    } else {
      updateBubble();
      maybeReact(c);
    }
  };
  put();
}

function maybeReact(c) {
  if (!S.settings.auto || S.paused || !c.auto) return;
  if (!chance(52)) return;
  setTimeout(() => {
    if (!S.settings.auto || S.paused || !c.auto) return;
    const r = pickNew(REACTIONS[c.id], c, "r");
    c.messages.push({ f: "them", t: r, ts: nowT() });
    const live = S.active === c.id && S.view === "chat";
    if (live) c.unread = 0;
    else { c.unread = (c.unread || 0) + 1; toast(c, r); }
    renderList();
    if (live) renderChat(); else updateBubble();
    if (chance(55)) planReply(c);
  }, rnd(2400, 5400));
}


/* ================= approval queue (notification-bar style) ================= */
S.approvals = [];
let apprSeq = 0;
function needsApproval(c, incomingText, parts) {
  if (S.settings.approval === false) return "";
  const intent = detect(incomingText);
  const whole = (incomingText + " " + parts.join(" ")).toLowerCase();
  if (c.mode === "assist") return (c.app || "Chat") + " assist mode";
  const goal = (S.memory.people && S.memory.people[c.id] || {}).goal;
  const romantic = /\b(love|miss you|miss u|cute|date|night ?out|ghumne|dinner|jaan|baby|crush)\b/.test(whole);
  if (["invite", "plan"].includes(intent)) return "Plan / commitment";
  if (goal === "hangout" && ["invite", "plan", "food"].includes(intent)) return "Your hangout goal";
  if (romantic) return "Romantic tone";
  return "";
}
function queueApproval(c, parts, reason) {
  const last = [...c.messages].reverse().find(m => m.f === "them");
  S.approvals = S.approvals.filter(a => a.cid !== c.id);
  S.approvals.push({ id: ++apprSeq, cid: c.id, parts: parts.slice(), reason, incoming: last ? last.t : "", t: nowT() });
  logAct(c, "waiting your approval · " + reason.toLowerCase());
  toast(c, "Jarvis needs your approval");
  renderApprovals();
}
function renderApprovals() {
  const box = $("#approvals");
  if (!box) return;
  if (!S.approvals.length) { box.innerHTML = ""; return; }
  box.innerHTML = S.approvals.map(a => {
    const c = CONTACTS[a.cid];
    return `<div class="apprcard">
      <div class="apprhead">
        <span class="tavatar" style="background:${c.av}">${c.init}</span>
        <div style="flex:1;min-width:0"><b>Jarvis · ${c.name}</b><span>needs your approval · ${esc(a.reason)}</span></div>
        <span style="font-size:10px;color:#625f7c">${a.t}</span>
      </div>
      <div class="apprbody">Her: “${esc(a.incoming)}”
        <div class="draft">Draft: ${esc(a.parts.join("  ⏎  "))}</div>
      </div>
      <div class="apprbtns">
        <button class="ok" data-appr="approve" data-id="${a.id}">✓ Send</button>
        <button class="ed" data-appr="edit" data-id="${a.id}">Edit</button>
        <button class="no" data-appr="dismiss" data-id="${a.id}">Dismiss</button>
      </div>
    </div>`;
  }).join("");
}
function dropApproval(id) {
  const a = S.approvals.find(x => x.id === id);
  S.approvals = S.approvals.filter(x => x.id !== id);
  renderApprovals();
  return a;
}
$("#approvals").addEventListener("click", e => {
  const b = e.target.closest("[data-appr]");
  if (!b) return;
  const a = dropApproval(+b.dataset.id);
  if (!a) return;
  const c = CONTACTS[a.cid];
  if (b.dataset.appr === "approve") {
    logAct(c, "you approved the draft");
    if (S.active === c.id) { c.unread = 0; renderChat(); }
    sendParts(c, a.parts);
  } else if (b.dataset.appr === "edit") {
    logAct(c, "you took over the draft");
    openChat(c.id);
    const inp = $("#composer");
    inp.value = a.parts.join(" ");
    inp.focus();
  } else {
    logAct(c, "draft dismissed · left for you", true);
    renderList(); renderSheet(); updateBubble();
  }
});

/* ================= simulation ================= */
let simTimer = null;
function scheduleSim(delay) {
  clearTimeout(simTimer);
  simTimer = setTimeout(() => {
    if (!S.settings.auto || S.paused) { scheduleSim(5000); return; }
    let c = S.active ? CONTACTS[S.active] : pick(Object.values(CONTACTS));
    if (S.active && chance(30)) c = pick(Object.values(CONTACTS));
    if (!c.typing && !onHold(c)) incoming(c, pickNew(OPENERS[c.id], c, "o"));
    scheduleSim(rnd(9000, 15000));
  }, delay);
}

function manualSend() {
  const c = CONTACTS[S.active];
  if (!c) return;
  const inp = $("#composer");
  const t = inp.value.trim();
  if (!t) return;
  inp.value = "";
  c.messages.push({ f: "me", ai: false, t, ts: nowT() });
  c.holdUntil = Date.now() + 25000;
  c.typing = false;
  clearTimeout(c.tm);
  learnFromUser(t);
  logAct(c, "you jumped in · Mimic holding 25s");
  renderChat(); renderList();
  inp.focus();
}

/* ================= wiring ================= */
$("#chatList").addEventListener("click", e => {
  const row = e.target.closest(".chatrow");
  if (row) openChat(row.dataset.id);
});
$("#backBtn").addEventListener("click", closeChat);
$("#sendBtn").addEventListener("click", manualSend);
$("#composer").addEventListener("keydown", e => { if (e.key === "Enter") manualSend(); });

$("#chatAuto").addEventListener("click", () => {
  const c = CONTACTS[S.active];
  if (!c) return;
  c.auto = !c.auto;
  c.typing = false;
  clearTimeout(c.tm);
  if (c.auto) {
    const l = c.messages[c.messages.length - 1];
    if (l && l.f === "them") planReply(c);
  }
  logAct(c, c.auto ? "takeover resumed" : "takeover paused by you");
  renderChat(); renderList(); renderSheet(); updateBubble();
});

$("#closeSheet").addEventListener("click", closeSheet);
$("#scrim").addEventListener("click", closeSheet);

$$(".tabs button").forEach(b => {
  b.addEventListener("click", () => {
    $$(".tabs button").forEach(x => x.classList.toggle("on", x === b));
    $$(".pane").forEach(p => p.classList.toggle("on", p.id === "tab-" + b.dataset.tab));
  });
});

$$('input[type=range][data-k]').forEach(inp => {
  inp.addEventListener("input", () => {
    S.settings[inp.dataset.k] = +inp.value;
    const lab = $("#v-" + inp.dataset.k);
    if (lab) lab.textContent = inp.value;
    saveMemory(true);
    $$(".preset").forEach(x => x.classList.remove("on"));
  });
});

const PRESETS = {
  hinglish: { humor: 72, warmth: 80, chaos: 40, emoji: 42, slang: 70, brevity: 45, punjabi: 40, hindi: 22 },
  pind: { humor: 92, warmth: 72, chaos: 65, emoji: 52, slang: 95, brevity: 55, punjabi: 95, hindi: 12 },
  polite: { humor: 32, warmth: 78, chaos: 10, emoji: 15, slang: 20, brevity: 30, punjabi: 25, hindi: 10 },
  soft: { humor: 22, warmth: 100, chaos: 12, emoji: 38, slang: 35, brevity: 40, punjabi: 55, hindi: 15 },
};
function applyPreset(name) {
  Object.assign(S.settings, PRESETS[name]);
  $$('input[type=range][data-k]').forEach(inp => {
    inp.value = S.settings[inp.dataset.k];
    const lab = $("#v-" + inp.dataset.k);
    if (lab) lab.textContent = inp.value;
  });
  $$(".preset").forEach(b => b.classList.toggle("on", b.dataset.preset === name));
  saveMemory(true);
}
$$(".preset").forEach(b => b.addEventListener("click", () => applyPreset(b.dataset.preset)));

$("#autoSwitch").addEventListener("change", e => {
  S.settings.auto = e.target.checked;
  S.paused = !e.target.checked;
  if (S.settings.auto) {
    Object.values(CONTACTS).forEach(c => {
      const l = c.messages[c.messages.length - 1];
      if (c.auto && l && l.f === "them") planReply(c);
    });
  } else {
    Object.values(CONTACTS).forEach(c => { c.typing = false; clearTimeout(c.tm); });
  }
  S.log.unshift({ t: nowT(), text: S.settings.auto ? "auto-pilot resumed" : "auto-pilot paused", warn: false });
  renderSheet(); updateBubble();
  if (S.active) renderChat();
  renderList();
});

$("#contactToggles").addEventListener("change", e => {
  const id = e.target.dataset.ct;
  if (!id) return;
  const c = CONTACTS[id];
  c.auto = e.target.checked;
  if (!c.auto) { c.typing = false; clearTimeout(c.tm); }
  logAct(c, c.auto ? "takeover on" : "takeover off");
  renderSheet(); renderList();
  if (S.active === id) renderChat();
  updateBubble();
});

$("#rApproval").checked = S.settings.approval !== false;
$("#rApproval").addEventListener("change", e => { S.settings.approval = e.target.checked; saveMemory(true); });
$("#rDisclose").checked = S.settings.disclosure;
$("#rQuiet").checked = S.settings.quiet;
$("#rSensitive").checked = S.settings.sensitive;
$("#rFamily").checked = S.settings.family;
$("#rDisclose").addEventListener("change", e => { S.settings.disclosure = e.target.checked; if (S.active) renderChat(); });
$("#rQuiet").addEventListener("change", e => { S.settings.quiet = e.target.checked; });
$("#rSensitive").addEventListener("change", e => { S.settings.sensitive = e.target.checked; });
$("#rFamily").addEventListener("change", e => {
  S.settings.family = e.target.checked;
  if (e.target.checked) {
    Object.values(CONTACTS).filter(c => c.family).forEach(c => { c.typing = false; clearTimeout(c.tm); });
  }
});

$("#testHandoff").addEventListener("click", () => {
  const c = S.active ? CONTACTS[S.active] : pick(Object.values(CONTACTS));
  closeSheet();
  if (S.view === "list") openChat(c.id);
  setTimeout(() => incoming(c, pick(["is this ai?", "call me when you can", "i need to tell you something"])), 500);
});

$("#nudge").addEventListener("click", () => {
  const c = S.active ? CONTACTS[S.active] : pick(Object.values(CONTACTS));
  incoming(c, pickNew(OPENERS[c.id], c, "o"));
  closeSheet();
  if (S.view === "list") openChat(c.id);
  else renderChat();
});


/* ================= twin memory UI ================= */
const ENGINE_LABELS = {
  "mock": "Prototype mock",
  "gemini-free": "Free Gemini",
  "groq-free": "Free Groq",
  "openrouter-free": "Free OpenRouter",
  "local": "Local on-phone",
  "cheap-paid": "Cheap paid backup",
};
function setIfIdle(id, val) {
  const el = document.getElementById(id);
  if (!el || document.activeElement === el) return;
  if (el.value !== val) el.value = val;
}
function renderTwin() {
  const m = S.memory, st = m.stats;
  const sel = $("#engineSel");
  if (sel) sel.value = m.model || "mock";
  const chip = $("#engineChip");
  if (chip) chip.textContent = "✳ engine: " + (ENGINE_LABELS[m.model] || m.model) + " · voice: your twin memory";
  setIfIdle("memIdentity", m.identity || "");
  setIfIdle("memInterests", m.interests || "");
  const cid = $("#memContact") ? $("#memContact").value : "simran";
  setIfIdle("memContactNote", (m.contacts && m.contacts[cid]) || "");
  const ex = $("#exList");
  if (ex) {
    ex.innerHTML = m.examples.length
      ? m.examples.map((e, i) => `<span class="exchip">${esc(e)}<button data-ex="${i}" aria-label="remove">✕</button></span>`).join("")
      : '<span class="empty">no lines yet — add 3-4 lines that sound like you</span>';
  }
  const sEl = $("#twSamples"), aEl = $("#twAvgLen"), gEl = $("#twSlang");
  if (sEl) sEl.textContent = st.samples;
  if (aEl) aEl.textContent = st.samples ? Math.round(st.words / st.samples) + "w" : "—";
  if (gEl) gEl.textContent = st.samples ? Math.round(st.slang / Math.max(1, st.samples) * 100) + "%" : "—";
  const pp = $("#promptPreview");
  if (pp) pp.textContent = buildBehaviorPrompt(S.active ? CONTACTS[S.active] : null);
  const prof = $("#personProfile");
  const pc = CONTACTS[cid];
  if (prof && pc) prof.textContent = personProfileText(pc);
  const pg = $("#personGoal");
  const goal = (S.memory.people && S.memory.people[cid] || {}).goal || "chat";
  if (pg && document.activeElement !== pg) pg.value = goal;
}
function syncSlidersFromSettings() {
  $$('input[type=range][data-k]').forEach(inp => {
    inp.value = S.settings[inp.dataset.k];
    const lab = $("#v-" + inp.dataset.k);
    if (lab) lab.textContent = inp.value;
  });
}
$("#engineSel").addEventListener("change", e => {
  S.memory.model = e.target.value;
  saveMemory();
  renderTwin();
  S.log.unshift({ t: nowT(), text: "engine → " + (ENGINE_LABELS[S.memory.model] || S.memory.model) + " · twin memory unchanged", warn: false });
  S.log = S.log.slice(0, 7);
  renderSheet();
});
$("#memIdentity").addEventListener("input", e => { S.memory.identity = e.target.value; saveMemory(true); renderTwin(); });
$("#memInterests").addEventListener("input", e => { S.memory.interests = e.target.value; saveMemory(true); renderTwin(); });
$("#memContact").addEventListener("change", renderTwin);
$("#memContactNote").addEventListener("input", e => {
  const id = $("#memContact").value;
  S.memory.contacts[id] = e.target.value;
  saveMemory(true);
  renderTwin();
});
function addExample() {
  const inp = $("#exInput");
  const v = inp.value.trim();
  if (!v) return;
  S.memory.examples.push(v.slice(0, 120));
  if (S.memory.examples.length > 40) S.memory.examples = S.memory.examples.slice(-40);
  inp.value = "";
  saveMemory();
  renderTwin();
  inp.focus();
}
$("#exAdd").addEventListener("click", addExample);
$("#exInput").addEventListener("keydown", e => { if (e.key === "Enter") addExample(); });
$("#exList").addEventListener("click", e => {
  const b = e.target.closest("[data-ex]");
  if (!b) return;
  S.memory.examples.splice(+b.dataset.ex, 1);
  saveMemory();
  renderTwin();
});
$("#memExport").addEventListener("click", () => {
  const pkg = { app: "Mimic Twin Memory", version: 1, exportedAt: new Date().toISOString(), settings: S.settings, memory: S.memory };
  $("#memJson").value = JSON.stringify(pkg, null, 2);
  const note = $("#memSaved");
  if (note) note.textContent = "exported — copy this JSON anywhere";
});
$("#memImportBtn").addEventListener("click", () => {
  const note = $("#memSaved");
  try {
    const parsed = JSON.parse($("#memJson").value);
    const m = parsed && parsed.memory ? parsed.memory : parsed;
    if (!m || typeof m !== "object" || !("identity" in m)) throw new Error("bad pack");
    const d = defaultMemory();
    S.memory = Object.assign(d, m);
    S.memory.contacts = Object.assign(defaultMemory().contacts, m.contacts || {});
    S.memory.stats = Object.assign({ samples: 0, words: 0, emoji: 0, slang: 0, lower: 0 }, m.stats || {});
    if (parsed.settings) Object.assign(S.settings, parsed.settings);
    if (!S.memory.model) S.memory.model = "mock";
    saveMemory(true);
    syncSlidersFromSettings();
    renderTwin();
    renderSheet();
    if (note) note.textContent = "memory imported · saved on this device";
  } catch (_) {
    if (note) note.textContent = "import failed — paste a valid exported JSON";
  }
});


$("#personGoal").addEventListener("change", e => {
  const id = $("#memContact").value;
  const c = CONTACTS[id];
  if (!(S.memory.people && S.memory.people[id])) {
    analyzeChatText(c.messages.filter(m => m.f === "them").map(m => m.t).join("\n"), id);
  }
  S.memory.people[id].goal = e.target.value;
  saveMemory();
  renderTwin();
  logAct(c, "goal set · " + e.target.selectedOptions[0].textContent.replace("Goal: ", ""));
});
$("#analyzeChat").addEventListener("click", () => {
  const id = $("#memContact").value;
  const c = CONTACTS[id];
  const raw = $("#chatPaste").value.trim() ||
    c.messages.filter(m => m.f === "them").map(m => c.name + ": " + m.t).join("\n");
  analyzeChatText(raw, id);
  renderTwin();
  logAct(c, "person profile built from chats");
});

/* ================= bubble drag ================= */
const bubbleEl = $("#bubble");
const phoneEl = $("#phone");
let drag = null;
const BUB = 57, PAD = 8;

function placeBubble(x, y) {
  const r = phoneEl.getBoundingClientRect();
  x = Math.max(PAD, Math.min(r.width - BUB - PAD, x));
  y = Math.max(46, Math.min(r.height - BUB - 10, y));
  bubbleEl.style.left = x + "px";
  bubbleEl.style.top = y + "px";
  bubbleEl.style.right = "auto";
  bubbleEl.style.bottom = "auto";
}
bubbleEl.addEventListener("pointerdown", e => {
  const br = bubbleEl.getBoundingClientRect();
  drag = { dx: e.clientX - br.left, dy: e.clientY - br.top, sx: e.clientX, sy: e.clientY, moved: false };
  try { bubbleEl.setPointerCapture(e.pointerId); } catch (_) {}
});
bubbleEl.addEventListener("pointermove", e => {
  if (!drag) return;
  if (Math.hypot(e.clientX - drag.sx, e.clientY - drag.sy) > 6) drag.moved = true;
  if (!drag.moved) return;
  const r = phoneEl.getBoundingClientRect();
  placeBubble(e.clientX - r.left - drag.dx, e.clientY - r.top - drag.dy);
});
bubbleEl.addEventListener("pointerup", () => {
  if (!drag) return;
  const moved = drag.moved;
  drag = null;
  if (!moved) sheetOpen ? closeSheet() : openSheet();
});
bubbleEl.addEventListener("pointercancel", () => { drag = null; });

window.addEventListener("resize", () => {
  const r = phoneEl.getBoundingClientRect();
  const left = parseFloat(bubbleEl.style.left);
  const top = parseFloat(bubbleEl.style.top);
  if (Number.isFinite(left) && Number.isFinite(top)) placeBubble(left, top);
  else placeBubble(r.width - BUB - 16, r.height - BUB - 120);
});

/* ================= boot ================= */
function boot() {
  Object.values(CONTACTS).forEach(c => {
    if (!(S.memory.people && S.memory.people[c.id])) {
      analyzeChatText(c.messages.filter(m => m.f === "them").map(m => m.t).join("\n"), c.id);
    }
  });
  const r = phoneEl.getBoundingClientRect();
  placeBubble(r.width - BUB - 16, r.height - BUB - 120);
  renderList();
  renderSheet();
  renderTwin();
  updateBubble();
  $("#clock").textContent = nowT();
  setInterval(() => { $("#clock").textContent = nowT(); }, 30000);
  setTimeout(() => {
    if (!S.settings.auto || S.paused) return;
    const c = CONTACTS.simran, first = "aaj da plan ki hai";
    const seen = c._seen || (c._seen = {});
    (seen.o || (seen.o = new Set())).add(first);
    incoming(c, first);
    scheduleSim(9000);
  }, 2600);
}
boot();
</script>
</body>
</html>
