# Mimic Jarvis

A personal **chat-twin / wingman** for text conversations — romanized Punjabi/Hinglish first, Hindi rare.

Mimic learns *your* behaviour into a portable **Behaviour Core** stored in the app (identity, typing fingerprint, your own example lines, per-friend notes, rules). Any reply engine — free Gemini/Groq/OpenRouter, a local on-phone model, or a cheap paid backup — receives the same Behaviour Core, so **switching models never changes your voice**.

## What it does

- Floating bubble over any messenger (prototype simulates WhatsApp-style chats)
- Replies in your voice (Punglish/Hinglish, short bubbles, human typing delays)
- **Person understanding:** paste/analyse previous chats per friend → topics, likes/dislikes, texting style, open loops. Conversations use interest callbacks and avoid repeats, so they stay interesting and consistent
- **Approval-first for sensitive moves:** plans, hangouts and romantic-tone drafts appear as notification cards — you Send / Edit / Dismiss before anything goes out
- **Safety handoffs:** serious/emotional/emergency topics step back to the owner; OTP/banking apps are hard-blocked in the real build
- **Trust graduation:** per friend — Off → Shadow (draft-only scoring) → Draft (you approve) → Auto

> Boundary by design: Mimic is an honest wingman. It does not manipulate people, pressure meetups, or hide behind deception. Goals are things like “good conversation”, “reconnect”, or “plan a comfortable hangout only if it’s clearly mutual” — and romantic/planning drafts always need the owner’s approval.

## Run the prototype

Open `index.html` in any browser. No build step needed.

To regenerate `index.html` from the source parts:

```bash
bash build.sh
```

Tap the ✳ bubble → **Twin Memory** to teach it your lines, analyse a friend’s chats, switch engines, and export/import your whole twin as JSON.

## Android app (`android/`)

Kotlin app (no Compose): floating bubble service, notification listener
(WhatsApp / Instagram / Snapchat / Telegram / SMS), approval notifications,
encrypted-by-OS on-device Twin Memory, safety gate, and a swappable reply
engine — offline mock, or any OpenAI-compatible endpoint (OpenRouter, Groq,
Gemini) with the API key stored only on the device.

WhatsApp/Telegram/SMS use Android's direct reply when the notification exposes
it. Instagram/Snapchat usually don't, so they run in **assist mode**: Mimic
prepares the draft in the approval card, copies it, and opens the chat — you
tap send. No unofficial clients, no accessibility auto-typing.

Build locally with Android Studio, or let GitHub Actions build a debug APK:
push to `main` → **Build Android APK** workflow → download the
`mimic-jarvis-debug-apk` artifact. Unit tests run in the same workflow.

## Repo layout

- `index.html` — the live prototype (GitHub Pages)
- `head.html`, `body.html`, `app1.js`, `app2.js` — prototype sources (`build.sh` concatenates them)
- `docs/ARCHITECTURE.md` — system design, memory schema, Android plan

## Roadmap

1. **Prototype** (done) — bubble, simulated chats, Twin Memory, person profiles, approvals
2. **Android MVP** — overlay bubble service, `NotificationListenerService`, official RemoteInput replies, encrypted on-device memory
3. **Real engines** — model router (free primary → local → cheap backup), script guard, spend caps
4. **Learning loop** — shadow-mode scoring, edit-diff learning, memory viewer, chat import
5. **Hardening** — OEM battery-killer handling, permission health checks, closed beta

No API keys belong in this repo. Keys stay on the device (Android Keystore) or behind a small proxy later.
