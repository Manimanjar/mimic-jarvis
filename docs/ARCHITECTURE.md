# Architecture

## Layers

```
Capture (Android notifications)
  -> Twin Memory (encrypted, on-device, exportable)
  -> Person Profiles (per friend: topics, likes/dislikes, style, open loops)
  -> Safety / Approval Gate (plans, romantic tone, commitments, serious topics)
  -> Model Router (free cloud -> local -> cheap backup, spend cap)
  -> Sender (official RemoteInput reply + human delays + grace cancel)
  -> Audit Log + Learning (approved / edited / dismissed drafts)
```

## Behaviour Core (model-independent)

The portable unit is a JSON memory pack. No model owns it; every engine receives the same pack:

- `identity`, `interests` — who the owner is when they talk
- `settings` — dials: Punjabi, Hindi (rare), humour, chaos, emoji, slang, brevity
- `examples[]` — the owner's own lines, used as style anchors and follow-ups
- `contacts{}` — per-friend behaviour notes (tone, boundaries)
- `people{}` — per-friend learned profiles:
  `{ topics[], likes[], dislikes[], traits{avgWords,style,emojiPerMsg,asksQuestions,humorous}, loops[], goal, summary }`
- `stats{}` — typing fingerprint learned from the owner's own sent messages
- `rules[]` — hard rules (romanized only, no Gurmukhi/Devanagari; OTP/banking blocked; spicy = tone only)

Export/Import in the prototype moves this pack between devices and engines unchanged.

## Person understanding

`analyzeChatText` (prototype heuristics; LLM extractor later) parses pasted/imported chats:

- skips the owner's own lines, analyses the friend's messages
- topic detection (cricket, music, food, travel, movies, shopping, fitness, work/study, family, memes, cars)
- like/dislike capture ("i love …", "i hate …", "boring …")
- style traits: avg words, emoji rate, question tendency, humour markers
- open loops: upcoming plans/dates mentioned
- conversation goal per friend (chat / hangout-if-mutual / reconnect / practical)

Reply generation uses profiles for interest callbacks (no-repeat topic rotation) so conversations stay specific and consistent instead of generic small talk.

## Approval flow

Drafts that touch plans/commitments, hangout goals, or romantic tone are queued as **approval cards** instead of being sent. In the Android build these are real notifications with Approve / Edit / Dismiss actions wired to the foreground service; the owner taps, Jarvis proceeds.

Serious topics (emergency, health, distress, money promises) never auto-send: hard handoff to the owner.

## Android plan (real build)

- `NotificationListenerService` → sender + text + reply action (WhatsApp/Telegram/SMS/Instagram)
- `WindowManager` overlay bubble (`TYPE_APPLICATION_OVERLAY`, draggable)
- Foreground service with health checks (battery whitelist guidance per OEM)
- Sending only via Android `RemoteInput` direct reply — no unofficial WhatsApp libraries, no accessibility auto-typing
- Encrypted Room DB + Android Keystore for keys/memory
- Model adapters behind one interface: Gemini free, Groq free, OpenRouter (free + cheap paid), local (MediaPipe/llama.cpp) — spend cap + fallback chain + script guard
