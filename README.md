# 📌 CuentaConMigo

## 📖 Description
**CuentaConMigo** is a personal finance app for Android, developed in **Kotlin** with **Jetpack Compose**.
It lets you track your money in one place: bank and cash accounts, expenses, savings, investments, loans and credit cards, with financial reports you can export to Excel.

You can also register a transaction **by voice**: say *"I spent twenty thousand on lunch with my debit card"* and the app fills in the type, account, category and amount for you, asking again for whatever is missing.

From a technical perspective, the app follows **Clean Architecture** with the **MVVM** pattern, stores everything locally with **Room**, and talks to a small **serverless backend** (Cloudflare Worker) that handles the AI calls, so no API key is ever shipped inside the APK.

> The app UI is in Spanish and amounts are in Colombian pesos (COP).

---

## ✨ Main Features
- 🏦 **Accounts:** bank, cash and digital wallet accounts with live balances and per-account history.
- 💸 **Transactions:** income, expenses and transfers between accounts, with custom categories and editable dates.
- 🎙️ **Voice input with AI:** speak a transaction and confirm it; missing data is asked for again.
- 🐷 **Savings & investments:** sub-accounts, yields, value fluctuations, assets and their liabilities.
- 💳 **Debts:** loans (given/received), simple debts and **credit cards**, including monthly statement **reconciliation** against the bank balance.
- 📊 **Reports:** income statement and expense share by category, with **Excel export** (custom XLSX writer, no external library).
- 💾 **Backup & restore** of the whole database from Settings.
- 🔄 **In-app update check** against a version manifest.
- 👥 **Multiple user profiles** and 🌙 **dark mode**.

---

## 🎥 Demo in Action

<p align="center">
  <img src="assets/demo.gif" alt="CuentaConMigo Demo" width="270"/>
</p>

---

## 🏗️ Architecture

```mermaid
flowchart LR
    A[Android app<br/>Compose · MVVM · Room] -- "POST /parse<br/>transcript + account names" --> W[Cloudflare Worker<br/>validation · rate limit · prompt]
    W -- "API key (secret)" --> O[OpenRouter<br/>LLM]
    O --> W
    W -- "clean JSON transaction" --> A
```

- **Android app** (`app/`): feature-based packages (`features/`) on top of a `domain/` layer (models, repository interfaces, ~45 single-purpose use cases) and a `core/` layer (Room database, DI, network, export, backup). All financial data stays on the device.
- **AI proxy** (`proxy/`): a TypeScript Cloudflare Worker. It validates the request, applies per-IP rate limiting, builds the prompt server-side, calls the model with a fixed configuration and returns a validated JSON transaction. The app never knows the provider or the key.

---

## 🛠️ Technologies Used
- **Languages:** Kotlin, TypeScript
- **UI:** Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** Clean Architecture, MVVM, use cases, repository pattern
- **Dependency Injection:** Dagger Hilt
- **Persistence:** Room (18 schema versions, explicit migrations)
- **Async:** Kotlin Coroutines & Flow
- **Networking:** OkHttp
- **Speech:** Android SpeechRecognizer
- **Backend:** Cloudflare Workers, Wrangler, OpenRouter
- **Testing:** JUnit 4 (200+ unit tests), Vitest (90+ Worker tests)
- **Build System:** Gradle (Kotlin DSL, version catalog)
- **IDE:** Android Studio

---

## 🚀 Installation & Execution

### 1. Clone the repository
```bash
git clone https://github.com/daniospina9/CuentaConMigo.git
cd CuentaConMigo
```

### 2. Open in Android Studio
- Import the project as an existing Gradle project.
- Sync the dependencies.
- Connect your device or use an Android emulator.
- Run the project with the Run ▶️ button.

Or, if you prefer, download the latest APK from the [releases page](https://github.com/daniospina9/releases/releases) and install it on your device.

### 3. AI voice setup (optional)
Voice input works out of the box: by default the app uses the author's public Worker, which is protected by rate limiting and a spending cap.

To use **your own backend** instead:
1. Create an API key at [OpenRouter](https://openrouter.ai/settings/keys) (set a credit limit).
2. Deploy the Worker:
   ```bash
   cd proxy
   npm install
   npx wrangler login
   npx wrangler secret put OPENROUTER_API_KEY
   npx wrangler deploy
   ```
3. Add the URL Wrangler prints to `local.properties` in the project root:
   ```properties
   AI_PROXY_URL=https://your-worker.your-subdomain.workers.dev
   ```

To run the Worker locally, copy `proxy/.dev.vars.example` to `proxy/.dev.vars`, put your key in it and run `npx wrangler dev`.

---

## 🔮 Roadmap / Future Improvements
- [ ] Conversational voice input: the app asks follow-up questions until the transaction is complete.
- [ ] Cloud synchronization with a companion web app.
- [ ] User authentication for the AI proxy.

---

## 🤝 Contributions
Contributions are welcome!

---

## 📄 License
This project is **source-available, not open source**. It is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE).

- ✅ You can read, study, fork and modify the code for personal, educational or other noncommercial purposes.
- ❌ Commercial use is not allowed without the author's permission. For a commercial license, contact [@daniospina9](https://github.com/daniospina9).

Required Notice: Copyright (c) 2026 Daniel Ospina (https://github.com/daniospina9)
