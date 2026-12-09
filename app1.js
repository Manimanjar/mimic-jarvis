<script>
/* ================= helpers ================= */
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = s => String(s).replace(/[&<>"']/g, m => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[m]));
const pick = a => a[Math.floor(Math.random() * a.length)];
const rnd = (a, b) => a + Math.random() * (b - a);
const chance = p => Math.random() * 100 < p;
const nowT = () => new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
const minsAgo = m => new Date(Date.now() - m * 60000).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });

/* ================= state ================= */
const S = {
  view: "list",
  active: null,
  paused: false,
  replies: 0,
  delaySum: 0,
  delayN: 0,
  log: [],
  settings: {
    auto: true, humor: 72, warmth: 80, chaos: 40, emoji: 42, slang: 75, brevity: 45,
    punjabi: 60, hindi: 12, disclosure: false, quiet: false, sensitive: true, family: false, approval: true,
  },
};

/* ================= twin memory (model-independent behaviour core) ================= */
const MEM_KEY = "mimic_twin_v1";
function defaultMemory() {
  return {
    model: "mock",
    identity: "casual desi friend — short replies, funny, full effort for close friends, respectful with elders",
    interests: "cricket, music, food, travel, memes, bikes",
    examples: ["oye fer?", "haan yaar, done.", "screenshot bhej", "tu tension na le"],
    contacts: {
      simran: "best friend · roast + meme tone ok · spicy-flirty joke energy only, never explicit · never formal English",
      garry: "work friend · short + practical · deadline mode · no bakwaas during office hours",
      mehak: "sweet friend · warm + teasing · decisive on small choices (pink/green type) · Instagram assist mode",
      kiara: "Snapchat friend · playful snaps-only energy · text here is rare, keep it short + funny · Snapchat assist mode",
      mummy: "respectful · no slang, no roast · caring close · photo request = 'baad ch pakka'",
    },
    people: {},
    rules: [
      "Reply romanized only. Punjabi/Hinglish first, Hindi rare. Never Gurmukhi or Devanagari script.",
      "Short casual messages, often split into 2 bubbles. Lowercase is fine.",
      "Never auto-reply to OTP, banking, or emergency topics — hand the chat back to the owner.",
      "Spicy means flirty / roast / meme tone with close friends only. No explicit content.",
    ],
    stats: { samples: 0, words: 0, emoji: 0, slang: 0, lower: 0 },
  };
}
function loadMemory() {
  const d = defaultMemory();
  try {
    const raw = localStorage.getItem(MEM_KEY);
    if (!raw) return d;
    const parsed = JSON.parse(raw);
    const m = (parsed && parsed.memory) ? parsed.memory : parsed;
    if (parsed && parsed.settings) Object.assign(S.settings, parsed.settings);
    if (!m || typeof m !== "object") return d;
    const out = Object.assign(d, m);
    out.contacts = Object.assign(defaultMemory().contacts, m.contacts || {});
    out.stats = Object.assign({ samples: 0, words: 0, emoji: 0, slang: 0, lower: 0 }, m.stats || {});
    if (!out.people || typeof out.people !== "object") out.people = {};
    if (!Array.isArray(out.examples)) out.examples = d.examples;
    if (!Array.isArray(out.rules)) out.rules = d.rules;
    return out;
  } catch (_) { return d; }
}
function saveMemory(quiet) {
  try {
    localStorage.setItem(MEM_KEY, JSON.stringify({ memory: S.memory, settings: S.settings }));
    if (!quiet) {
      const el = document.getElementById("memSaved");
      if (el) el.textContent = "saved on this device · " + nowT();
    }
  } catch (_) {}
}
S.memory = loadMemory();

function learnFromUser(text) {
  const st = S.memory.stats;
  const words = text.trim().split(/\s+/).filter(Boolean).length;
  st.samples++;
  st.words += words;
  if (/[\u{1F300}-\u{1F64F}\u{1F680}-\u{1F6FF}\u2728]/u.test(text)) st.emoji++;
  if (/\b(oye|yaar|fer|haan|hor|bas|kya|chal|bilkul|veere|kida)\b/i.test(text)) st.slang++;
  if (/^[a-z]/.test(text.trim())) st.lower++;
  saveMemory(true);
  if (typeof renderTwin === "function") renderTwin(true);
}

function buildBehaviorPrompt(contact) {
  const m = S.memory, s = S.settings, st = m.stats;
  const L = [];
  L.push("You are the owner's chat twin. Owner identity: " + (m.identity || "casual desi friend"));
  L.push("Language: romanized Punjabi/Hinglish first, Hindi rare. Never Gurmukhi or Devanagari. " +
    "Dial settings — Punjabi " + s.punjabi + "/100, Hindi " + s.hindi + "/100, humour " + s.humor +
    "/100, chaos " + s.chaos + "/100, emoji " + s.emoji + "/100, slang " + s.slang + "/100, brevity " + s.brevity + "/100.");
  if (m.interests) L.push("Owner interests/vibe: " + m.interests);
  if (st.samples > 0) {
    L.push("Owner typing fingerprint from " + st.samples + " own messages: avg " +
      Math.round(st.words / st.samples) + " words/msg, desi slang in " + Math.round(st.slang / st.samples * 100) +
      "%, emoji in " + Math.round(st.emoji / st.samples * 100) + "%, lowercase starts " + Math.round(st.lower / st.samples * 100) + "%.");
  }
  if (m.examples.length) {
    L.push("Write exactly like these owner lines:");
    m.examples.slice(0, 10).forEach(e => L.push("- " + e));
  }
  if (contact && m.contacts[contact.id]) L.push("This friend (" + contact.name + "): " + m.contacts[contact.id]);
  else {
    L.push("Per-friend behaviour:");
    Object.keys(m.contacts).forEach(id => {
      const c = CONTACTS[id];
      if (c) L.push("- " + c.name + ": " + m.contacts[id]);
    });
  }
  L.push("Hard rules:");
  m.rules.forEach(r => L.push("- " + r));
  L.push("Reply in 1-2 short bubbles. Call the owner 'tu' with friends, 'tusi' with elders. If the topic is serious, emotional, money, or an emergency — stop and hand back to the owner.");
  return L.join("\n");
}


/* ================= person understanding ================= */
const TOPIC_DEFS = [
  ["Cricket", /\b(cricket|ipl|match|kohli|rohit|wicket|batting|football)\b/i, "waise cricket ka scene kya hai aajkal — tu kis team pe hai full support?"],
  ["Music", /\b(singing|song|songs|music|playlist|gaana|gana|concert|arijit|album)\b/i, "acha music — aajkal loop pe kaunsa gaana chal raha hai tera?"],
  ["Food", /\b(food|eat|eats|hungry|khana|parantha|pizza|biryani|chai|coffee|cake|momos|restaurant|bhukh)\b/i, "khaane pe yaad aaya — tera comfort food kya hai, wo wala jo kabhi mana nahi hota?"],
  ["Travel", /\b(travel|trip|vacation|ghum|pahad|goa|manali|jaipur|delhi|leh|ladakh)\b/i, "travel wali baat — next trip ka koi plan hai dimag me, ya sirf scroll kar rahi hai?"],
  ["Movies", /\b(movie|movies|film|series|show|netflix|actor|actress|web series)\b/i, "movies/series pe — aajkal kya dekh rahi hai, kuch worth it mila?"],
  ["Shopping", /\b(shopping|clothes|dress|sale|jewellery|makeup|heels|sneakers)\b/i, "shopping ka scene — kuch naya lene ka plan hai ya bas window shopping chal rahi hai?"],
  ["Fitness", /\b(gym|workout|yoga|fitness|diet|running|weight|exercise)\b/i, "fitness ka update — workout wala routine chal raha hai ya chhutti mode?"],
  ["Work/Study", /\b(work|office|exam|study|studying|college|job|boss|meeting|class|assignment)\b/i, "work/study ka stress kaisa hai aajkal — thoda chill hua hai ya same drama?"],
  ["Family", /\b(mummy|papa|mom|dad|bhai|behen|sister|brother|family|cousin)\b/i, "ghar pe sab kaisa hai — koi naya drama ya sab peace me hai?"],
  ["Memes/Gossip", /\b(meme|memes|funny|gossip|drama|crush|posted|viral|reel|reels)\b/i, "waise aajkal feed pe kya chal raha hai — koi mazedaar reel mili kya?"],
  ["Cars/Bikes", /\b(car|cars|bike|bikes|royal enfield|drive|driving|roadtrip|scooty)\b/i, "gaadiyon/bike wali baat — tera dream ride kaunsa hai?"],
];
function cleanCapture(x) {
  return x.replace(/[.!?…]+.*$/, "").replace(/\s+(yaar|na|thi|tha|hai|hain|kyu|kyon|matlab)$/i, "").trim().slice(0, 34);
}
function uniqPush(arr, v) {
  const k = v.toLowerCase();
  if (v.length >= 2 && !arr.some(x => x.toLowerCase() === k)) arr.push(v);
}
function analyzeChatText(raw, contactId) {
  const lines = String(raw || "").split(/\n+/).map(x => x.trim()).filter(Boolean);
  const hers = [];
  for (const line of lines) {
    const m = line.match(/^([^:]{1,30}):\s*(.*)$/);
    if (m) {
      const who = m[1].trim().toLowerCase();
      if (["you", "me", "user", "mimic", "tu", "i"].includes(who)) continue;
      if (m[2].trim()) hers.push(m[2].trim());
    } else if (line) hers.push(line);
  }
  const msgs = hers.length ? hers : lines;
  const text = msgs.join("\n");
  const low = text.toLowerCase();
  const topics = TOPIC_DEFS.filter(d => d[1].test(text)).map(d => d[0]);
  const likes = [], dislikes = [];
  let mm;
  const likeRe = /\b(love|like|favourite|favorite|pasand|best|mast|obsessed)\b[^.\n]{0,28}/gi;
  while ((mm = likeRe.exec(low)) !== null) {
    const cap = cleanCapture(mm[0].replace(/^(love|like|favourite|favorite|pasand|best|mast|obsessed)\b/i, ""));
    uniqPush(likes, cap);
    if (likes.length >= 6) break;
  }
  const disRe = /\b(hate|hated|dislike|don'?t like|dont like|boring|bore|annoying|nahi pasand|ni pasand)\b[^.\n]{0,28}/gi;
  while ((mm = disRe.exec(low)) !== null) {
    const cap = cleanCapture(mm[0].replace(/^(hate|hated|dislike|don'?t like|dont like|boring|bore|annoying|nahi pasand|ni pasand)\b/i, ""));
    uniqPush(dislikes, cap);
    if (dislikes.length >= 6) break;
  }
  const words = text.split(/\s+/).filter(Boolean).length;
  const avg = msgs.length ? Math.round(words / msgs.length) : 0;
  const emojiN = (text.match(/[\u{1F300}-\u{1F64F}\u{1F680}-\u{1F6FF}\u2728]/gu) || []).length;
  const qN = (text.match(/\?/g) || []).length;
  const laughN = (text.match(/\b(haha+|hahaha|lol|lmao)\b/gi) || []).length;
  const traits = {
    avgWords: avg,
    style: avg <= 7 ? "short-burst texter" : avg >= 18 ? "detailed texter" : "medium texter",
    emojiPerMsg: msgs.length ? +(emojiN / msgs.length).toFixed(1) : 0,
    asksQuestions: msgs.length ? qN / msgs.length >= 0.35 : false,
    humorous: msgs.length ? laughN / msgs.length >= 0.25 : false,
  };
  const loops = msgs.filter(x => /\b(tomorrow|today|tonight|saturday|sunday|next week|kal|plan|coming|milte|chalte|weekend)\b/i.test(x))
    .slice(-2).map(x => x.slice(0, 80));
  const parts = [traits.style];
  if (topics.length) parts.push("big topics: " + topics.slice(0, 3).join(", "));
  if (likes.length) parts.push("likes: " + likes.slice(0, 3).join(", "));
  if (dislikes.length) parts.push("avoids: " + dislikes.slice(0, 2).join(", "));
  if (traits.emojiPerMsg >= 0.4) parts.push("emoji-friendly");
  if (traits.asksQuestions) parts.push("curious — asks back");
  if (traits.humorous) parts.push("jokes/laughs a lot");
  const prev = (S.memory.people && S.memory.people[contactId]) || {};
  if (!S.memory.people) S.memory.people = {};
  S.memory.people[contactId] = {
    topics, likes, dislikes, traits, loops,
    goal: prev.goal || "chat",
    summary: parts.join(" · "),
    updatedAt: nowT(),
  };
  saveMemory(true);
  return S.memory.people[contactId];
}
function personProfileText(c) {
  const p = S.memory.people && S.memory.people[c.id];
  if (!p) return "No profile yet — paste chats above and tap Analyse.";
  const L = ["“" + (p.summary || "—") + "”"];
  L.push("Topics: " + (p.topics.length ? p.topics.join(", ") : "—"));
  L.push("Likes: " + (p.likes.length ? p.likes.join(" · ") : "—"));
  L.push("Dislikes: " + (p.dislikes.length ? p.dislikes.join(" · ") : "—"));
  L.push("Style: " + p.traits.style + " · avg " + p.traits.avgWords + " words · emoji " + p.traits.emojiPerMsg + "/msg" + (p.traits.asksQuestions ? " · asks questions" : ""));
  if (p.loops.length) L.push("Open loops: " + p.loops.join(" | "));
  return L.join("\n");
}
function interestCallback(c) {
  const p = S.memory.people && S.memory.people[c.id];
  if (!p || !p.topics || !p.topics.length) return "";
  c._topicsUsed = c._topicsUsed || new Set();
  let avail = p.topics.filter(t => !c._topicsUsed.has(t));
  if (!avail.length) { c._topicsUsed.clear(); avail = p.topics.slice(); }
  const topic = pick(avail);
  c._topicsUsed.add(topic);
  const def = TOPIC_DEFS.find(d => d[0] === topic);
  return def ? def[2] : "";
}

const AV = {
  simran: "linear-gradient(135deg,#fb7185,#a855f7)",
  garry: "linear-gradient(135deg,#38bdf8,#6366f1)",
  mehak: "linear-gradient(135deg,#fbbf24,#f472b6)",
  mummy: "linear-gradient(135deg,#34d399,#0ea5e9)",
  kiara: "linear-gradient(135deg,#facc15,#a78bfa)",
};

/* ================= line banks (romanized, never Gurmukhi/Devanagari) ================= */
const BANK = {
  greet: [
    "oye hoye, aa gaya tu",
    "hor kida yaar?",
    "kya haal ne, veere",
    "oye, jinda hai ya bas online aa?",
    "haan bol, sunn raha haan",
    "aa gayi awaaz, das",
    "ghar hi haan yaar, tu das",
    "idhar hi haan, koi nawa scene?",
    "sat sri akal ji, ki scene hai",
  ],
  how: [
    "bas yaar, koi nawa scene ni. tu das",
    "chal raha hai sab, thoda drama chhod ke",
    "ekdum first class. tussi daso",
    "zindagi mast, bas jeb thodi khaali hai",
    "theek haan, bas neend poori ni ho rahi",
    "sab badhiya. bas mummy ne shaadi da topic fer chhed diya",
  ],
  invite: [
    "main taan ready haan, tu time das",
    "haan yaar, plan pakka. bas time adjust kar lena",
    "oye plan pakka? fer taan tayyar ho ja",
    "main ready haan, bas venue bata de",
    "chalo ho jaye, ghar baithe baithe dimaag kharab ho gaya",
    "haan, par pehla bata: khaana hai ya sirf khade rehna hai",
    "main in haan, bas 10 vaje ton pehla ghar aana hai",
  ],
  food: [
    "khaana? main taan hamesha ready haan",
    "agar paranthe ni hunde taan cancel",
    "chole bhature ya biryani, fer gal karan",
    "haan haan, kha liya. tu tension na le",
    "fer kuch order kar, khaana zaroori hai",
    "ghar da khaana best, par momos da apna maza hai",
    "chai te pakode? bas ehhi chahiye zindagi ch",
  ],
  work: [
    "oye office di baat na chhed, dimaag dukhta hai",
    "meeting ton meeting, bas ek hi scene hai",
    "kaam te khatam ni hunda yaar",
    "boss ne fer naya 'urgent' bhej diya",
    "deadline hai, chai hai, bas jindagi set hai",
    "salary aayi ni te kharcha pehla aa gaya",
  ],
  mood: [
    "oye kya hoya? bol",
    "tension na le yaar, sab thik ho jayega",
    "main sunn raha haan, poora dhyaan naal",
    "ki gal hai? kisi ne kuch keh diya?",
    "acha, fer chai te baithde haan",
    "hun das, kya scene hai",
    "ro mat, main haan na",
  ],
  plan: [
    "theek hai, 8 vaje. place main pakka karna",
    "plan simple: khaana, chai, ghar. bas",
    "main pahunch jaana, tu bas late na hona",
    "theek hai boss, jo tu kahe",
    "8 vaje pakka. late hoya taan chai teri",
  ],
  cancel: [
    "oye fer taan scene bach gaya",
    "theek hai yaar, par tere kol receipt pending hai",
    "koi ni, agla plan pakka",
    "bas ek condition: agli vaar tu treat",
  ],
  photo: [
    "photo baad ch, abhi theek ni lag raha",
    "abhi ni yaar, main ready ni haan",
    "ek minute, thoda theek ho ke bhejna",
    "pehla tu apni bhej",
  ],
  thanks: [
    "bas yaar, eh taan apna hi kaam hai",
    "shukriya di koi lod ni, tu bas khush rakh",
    "theek hai theek hai, bas yaad rakhna",
    "main taan free da therapist haan, advice thodi ghatiya hai",
  ],
  money: [
    "kitne paise? 'rehnde yaar' na keh, main yaad rakhna",
    "bhej diya, bas bank app fer drama na kare",
    "is vaar split pakka, fer hisaab saaf",
    "friday tak pakka, main bhoolna ni",
    "paise di tension na le, par treat vi bhool na",
  ],
  question: [
    "pata ni yaar, par main tere naal haan",
    "haan? matlab... haan",
    "soch ke dasna, dimaag thoda load hai",
    "kya pata, dekhte hain",
    "haan ya ni? haan. bas haan.",
    "tu bata, main kya kar sakna",
  ],
  gossip: [
    "oye send kar, mainu sab sunna hai",
    "screenshot bhej, abhi",
    "main taan wait ch hi si",
    "eh taan serial ton vi vadhia scene hai",
    "acha? fer kya hoya, poora suna",
  ],
  choice: [
    "peela. ni wait, neela. eh taan mushkil hai",
    "dono le le, jindagi chhoti hai",
    "jo tera dil kare, main taan dono ch savan",
    "peela. bas. final.",
  ],
  music: [
    "playlist ready hai, bhej di",
    "meri playlist 80% sad songs, 20% bhangra",
    "bhangra chahiye ya soft? dono hain",
    "naya gaana laga hai, sun ke das",
  ],
  default: [
    "hmm, aage bol, sunn raha haan",
    "oye ye taan interesting scene hai",
    "matlab? thoda detail ch",
    "bas kar, tu taan full drama kar raha hai",
    "noted. raat nu soch ke reply karna",
    "hahaha tu taan vella hai",
    "acha? fer?",
    "samajh ni aaya, par support poora hai",
  ],
};

const FOLLOW = ["fer?", "tu das na", "aur bata", "sach ch?", "acha, te?"];

const FOLLOWS = {
  invite: ["kitne vaje?", "kaun kaun aa raha hai?", "khaana pakka?", "mera vi naam likh le"],
  plan: ["kitne vaje?", "kaun aa raha hai?", "khaana pakka?"],
  food: ["kithe khaana hai?", "tu paying?", "chai vi milegi?"],
  mood: ["kya hoya yaar?", "ghar aa ja, chai pila", "sach bata"],
  question: ["tera kya take hai?", "tu das na", "fer?"],
  choice: ["konse wala?", "photo bhej"],
  music: ["kaunsa gaana?", "link bhej"],
  gossip: ["kisne kya kaha?", "screenshot bhej"],
};

const SECOND = [
  "aur haan, mainu bhukh lag rahi hai",
  "waise teri mummy ne shaadi da topic chheda ni abhi tak?",
  "chalo, milde haan",
  "oye ek minute, phone chhod ke aaya si",
  "bas, eda hi hai scene",
];

const EMOJI = ["😭", "😂", "💀", "🙏", "🤌", "🫠", "😎", "🥲", "✨"];

const PUNJ_PREFIX = ["oye ", "acha ", "yaar ", "veere "];
const PUNJ_SUFFIX = [" yaar", " fer", " ni"];
const HINDI_PREFIX = ["arre ", "matlab ", "bhai "];

const PERSONA = {
  mummy: {
    greet: ["haan mummy, bolo", "haan mummy, das"],
    food: [
      "haan mummy, kha liya. tu tension na le",
      "kha liya, ab tu bhi kha le",
      "ghar da khaana kha ke hi sona hai",
      "haan mummy, roti-sabzi dono kha li",
    ],
    mood: ["kya hua mummy? bata", "tension na le, sab theek hai", "neend poori ho rahi hai, tu fikar na kar"],
    question: ["bas do din, fer milde haan", "is hafte pakka", "ghar di yaad aa rahi hai"],
    photo: ["photo baad ch, pakka", "abhi nahi mummy, fer bhej diya", "haan haan, thoda wait"],
    gossip: ["acha? kadi di gal hai?", "theek hai, main puchhna", "acha? jaldi bata"],
    default: ["acha mummy", "theek hai mummy, dhyan rakh", "haan ji, das", "photo baad ch, pakka"],
  },
};

const SENSITIVE = [
  "is this ai", "is this a bot", "are you a bot", "are you real", "who is this",
  "are you okay", "are you ok", "i'm not okay", "im not okay", "call me",
  "emergency", "hospital", "passed away", "funeral", "i need help",
  "i need to tell you something", "yaar sach bata", "kuch ho gaya hai",
];

const OPENERS = {
  simran: [
    "oye hor kithe hai tu", "aaj da plan ki hai", "main bore ho rahi haan, kuch kar",
    "suniye ji, reply da time aa gaya", "tera crush online aa 💀",
    "main bhukhi haan, kuch khaana bana", "agar main cancel karaan taan bura mat manna",
    "ik gal das, sach das",
  ],
  garry: [
    "oye deck bhej diya?", "main coffee lai raha haan, tera vi laavan?",
    "meeting 4 vaje shift ho gayi", "tu chup kyon hai, shak hunda hai",
    "friday da plan pakka hai?", "client fer naya drama kar raha hai",
    "main kyon haan is project ch",
  ],
  mehak: [
    "oye mainu ik naya cafe mili, bahut cute hai", "pink laavan ya green?",
    "meri life da chhota crisis chal raha hai", "saturday free hai?",
    "apni playlist bhej na, naya music chahiye", "ik cake da naam 'the situation' hai 😭",
    "main ik lamp naal pyaar ch pai haan",
  ],
  kiara: [
    "snap kholi toh text ni tha, ye kya scene hai 😭", "mera streak toot jayega, kuch bhej",
    "snap bhej jaldi, boring hai din", "yeh wala snap dobara bhej, delete ho gaya",
    "online hai snap pe ya ghost mode me hai tu",
  ],
  mummy: [
    "beta roti kha li?", "ghar aana kadon hai?", "main ik forward bhejya, padh le",
    "tere cousin di engagement pakki ho gayi, pata hai?", "papa nu call kar",
    "theek se neend aandi hai na?", "shaadi di gal kadi karni hai",
  ],
};

const REACTIONS = {
  simran: ["hahaha tu taan pagal hai", "wait, gal taan sahi hai", "LMAO bas kar",
    "main mar gayi hans ke", "par jawab de na", "tu sab ton vadhia hai (kadi kadi)"],
  garry: ["lol theek hai", "noted", "tu taan impossible hai", "chal deal",
    "weirdly helpful si", "haan haan, samajh gaya", "main ignore karda haan eh gal"],
  mehak: ["hahaha love it", "tu bahut funny hai yaar", "haan taan sahi",
    "mainu pata si tu ehhi kehna", "perfect 🥰", "details bhej de"],
  kiara: ["hahaha snap wala scene hai", "bol bol, snap pe mat bhej text kar 😭",
    "streak bach gaya, thank you", "tu toh full ghost nikla snap pe"],
  mummy: ["theek hai beta", "acha acha", "photo bhej", "papa nu das dendi haan",
    "jhoot mat bol", "khaana kha le, dubla lag raha hai"],
};

const CONTACTS = {
  simran: {
    id: "simran", name: "Simran", tag: "best friend", av: AV.simran, init: "S", unread: 1, auto: true, online: "online", app: "WhatsApp", mode: "direct",
    messages: [
      { f: "them", t: "oye hor kithe gayab hai tu? aaj plan hai ya nahi 👀", ts: minsAgo(26) },
      { f: "me", ai: true, t: "gayab ni haan yaar, bas phone silent si 😌", ts: minsAgo(24) },
      { f: "them", t: "eh taan ghosting da desi version hai", ts: minsAgo(23) },
      { f: "me", ai: true, t: "ghosting ni, 'me time' kehnde ne is nu", ts: minsAgo(22) },
    ],
  },
  garry: {
    id: "garry", name: "Garry", tag: "work friend", av: AV.garry, init: "G", unread: 0, auto: true, online: "last seen 2m ago", app: "WhatsApp", mode: "direct",
    messages: [
      { f: "them", t: "bro deck bhej diya? client ne fer puchh liya", ts: minsAgo(88) },
      { f: "me", ai: true, t: "bhej diya. important cheezein bold kar diya, boss vi miss ni kar sakda", ts: minsAgo(86) },
      { f: "them", t: "tu taan menace hai. shukriya", ts: minsAgo(85) },
    ],
  },
  mehak: {
    id: "mehak", name: "Mehak", tag: "the sweet one", av: AV.mehak, init: "M", unread: 2, auto: true, online: "online", app: "Instagram", mode: "assist",
    messages: [
      { f: "them", t: "mainu ik naya cafe mili, bahut cute hai, chalna hai zaroor", ts: minsAgo(134) },
      { f: "me", ai: true, t: "bas bol. cake hai ya sirf coffee da scene hai", ts: minsAgo(132) },
      { f: "them", t: "cake hai yaar. main monster taan ni haan", ts: minsAgo(130) },
      { f: "them", t: "toh saturday?", ts: minsAgo(12) },
    ],
  },
  kiara: {
    id: "kiara", name: "Kiara", tag: "snapchat friend", av: AV.kiara, init: "K", unread: 1, auto: true,
    online: "on Snapchat · assist mode", app: "Snapchat", mode: "assist",
    messages: [
      { f: "them", t: "snap kholi maine, text kahan hai 👀", ts: minsAgo(40) },
      { f: "me", t: "snap me text ni hota, ye chat hai 😌", ts: minsAgo(38) },
      { f: "them", t: "ohhh toh yahaan text karte hai. streak ka kya hoga fir", ts: minsAgo(12) },
    ],
  },
  mummy: {
    id: "mummy", name: "Mummy", tag: "family", av: AV.mummy, init: "M", unread: 0, auto: true, family: true, app: "WhatsApp", mode: "direct",
    online: "last seen yesterday", persona: "mummy",
    messages: [
      { f: "them", t: "beta, roti kha li?", ts: minsAgo(180) },
      { f: "me", ai: true, t: "haan mummy, poora khaana kha liya", ts: minsAgo(178) },
      { f: "them", t: "photo bhej", ts: minsAgo(176) },
      { f: "me", ai: true, t: "pehla tu kha le, fer photo di gal karge", ts: minsAgo(175) },
    ],
  },
};

/* ================= intent + voice ================= */
function detect(text) {
  const t = text.toLowerCase();
  if (/^(hi|hey|hello|yo|sup|oye|oi|sat sri akal|ssa|ram ram|namaste|ki haal|kya haal|kida)\b/.test(t)) return "greet";
  if (/\b(kida|kaise|haal|how are|how r|wyd|whats up|what'?s up|kidhar|kahan|chal raha|scene kya)\b/.test(t)) return "how";
  if (/answer the question|just answer|jawab de|what'?s the plan|kya plan|plan kya|the plan/.test(t)) return "plan";
  if (/\b(plan|wanna|want to|down for|chal|chalo|chalna|jaiye|milte|aaja|aa ja|tonight|tomorrow|saturday|friday|free)\b/.test(t)) return "invite";
  if (/\b(cancel|nahi aa|ni aa|rehnde|rehne de|postpone|reschedule|rain ?check|bura mat mann)\b/.test(t)) return "cancel";
  if (/\b(posted|screenshot|gossip|drama|crush|shaadi|engagement|pata hai|suna|dekha)\b/.test(t)) return "gossip";
  if (/\b(playlist|music|song|gaana|gana|bhangra|album)\b/.test(t)) return "music";
  if (/\b(pink|green|peela|neela|lal|kaunsa|konsa|which one|ya ye|ya wo)\b/.test(t)) return "choice";
  if (/\b(tired|thak|bored|bore|sad|dukhi|tension|pareshan|stressed|khush|happy|rona|crisis|bimar|sick|neend|bad day)\b/.test(t)) return "mood";
  if (/\b(food|eat|hungry|khana|khaana|roti|parantha|paranthe|chai|coffee|cake|pizza|biryani|momos|bhukh|bhukha|bhukhi|starving|cafe|café)\b/.test(t)) return "food";
  if (/\b(work|office|meeting|boss|deck|deadline|client|project|exam|study|college|class|email|salary)\b/.test(t)) return "work";
  if (/\b(money|pay|owe|paise|paisa|udhaar|broke|bill|split|rent|treat|bank)\b/.test(t)) return "money";
  if (/\b(thanks|thank you|shukriya|dhanyavaad|ty)\b/.test(t)) return "thanks";
  if (/\b(photo|pic|selfie|tasveer)\b/.test(t)) return "photo";
  if (/\?|^(kya|kyun|kyon|kahan|kadon|kaun|kaise|konsa|kaunsa|tu|tusi|did|do|are|is|can|could|should|would)\b/.test(t)) return "question";
  return "default";
}

function pickNew(list, c, key) {
  const seen = c._seen || (c._seen = {});
  const used = seen[key] || (seen[key] = new Set());
  const avail = list.filter(x => !used.has(x));
  if (!avail.length) { used.clear(); return pick(list); }
  const v = pick(avail); used.add(v); return v;
}

function styleLine(p, s, it, persona) {
  const isMummy = persona === "mummy";
  let t = p;
  if (chance(s.slang * 0.4)) t = t.toLowerCase();
  if (chance(s.slang * 0.45)) {
    t = t.replace(/\byou\b/gi, "tu").replace(/\byour\b/gi, "tera")
         .replace(/\bplease\b/gi, "pls").replace(/\bokay\b/gi, "theek")
         .replace(/\bthanks\b/gi, "shukriya").replace(/\bvery\b/gi, "bahut");
  }
  const startsWithParticle = /^(oye|acha|yaar|veere|haan|bas|theek|chalo|bhai|arre|matlab)\b/.test(t);
  const alreadyYaar = /\byaar\b/.test(t.slice(0, 14));
  if (!isMummy && !startsWithParticle && !alreadyYaar && chance(s.punjabi * 0.38)) t = pick(PUNJ_PREFIX) + t;
  if (chance(s.punjabi * 0.24) && t.length > 12 && !/[?]$/.test(t) && !/(yaar|ni|fer)$/.test(t)) {
    t += pick(PUNJ_SUFFIX);
  }
  if (!isMummy && chance(s.hindi * 0.28)) t = pick(HINDI_PREFIX) + t;
  const softIntent = it === "mood" || it === "cancel";
  if (!isMummy && !softIntent && chance(s.emoji * 0.85) && t.length > 14 && !/[?]$/.test(t) &&
      !/[😭😂💀🙏🤌🫠😎🥲✨]/u.test(t)) {
    t += " " + pick(EMOJI);
  }
  if (chance(12)) t = t.replace(/^(\w)/, m => m.toLowerCase());
  return t.trim();
}

function compose(text, c) {
  const s = S.settings;
  const it = detect(text);
  const bank = (c.persona && PERSONA[c.persona] && PERSONA[c.persona][it]) || BANK[it] || BANK.default;
  const parts = [pickNew(bank, c, "i:" + it)];
  const followChance = 56 - s.brevity * 0.45;
  const followOk = ["invite", "question", "mood", "default", "cancel", "choice", "plan", "gossip"].includes(it);
  if (followOk && chance(followChance) && !/[?]$/.test(parts[0])) {
    const learned = !c.persona && S.memory.examples.length && chance(35);
    parts.push(pickNew(learned ? S.memory.examples : (FOLLOWS[it] || FOLLOW), c, "f:" + it));
  }
  if (parts.length === 1 && !c.persona && ["default", "question", "invite", "mood"].includes(it) && chance(s.chaos * 0.28)) {
    parts.push(pickNew(SECOND, c, "s"));
  }
  if (!c.persona && parts.length === 1 && ["default", "question", "mood"].includes(it) && chance(30)) {
    const cb = interestCallback(c);
    if (cb) parts.push(cb);
  }
  return parts.map(p => styleLine(p, s, it, c.persona)).filter(Boolean);
}
