# BLAAK SEEK AI — Architecture, Deployment, API & Verification Guide

## 1. Architecture Overview
- **Android Client (`com.example` / `com.aistudio.blaakseek.kqrxzm`)**: Native Kotlin, Jetpack Compose, Material 3, MVVM (`MainViewModel`), Room local database (`AppDatabase`), DataStore Preferences, Retrofit + OkHttp WebSocket client (`DeltaExchangeAdapter`), deterministic causal ICT Engine (`IctEngine`), Multi-Timeframe Engine (`MultiTimeframeEngine`), Rule-Based Decision Engine (`AnalysisDecisionEngine`), Risk Calculator (`RiskCalculator`), Causal Backtester (`BacktestingEngine`), Paper Trading Engine (`PaperTradingRepository`), Trade Journal (`JournalRepository`), and Gemini AI via Firebase AI Logic (`GeminiAnalysisService`) protected by Firebase App Check.
- **Secure Backend (`/backend`)**: Optional Node.js + TypeScript service for Cloud Run when read-only private Delta account endpoints are needed without ever placing API keys or secrets inside the Android APK.

## 2. Delta Exchange Public Market-Data Mode (Default)
The Android app operates out-of-the-box in **Public Market-Data Mode** using official Delta Exchange v2 public endpoints:
- `GET /v2/products` — Dynamic product discovery (Perpetuals, Futures, Options, Spot).
- `GET /v2/tickers` & `GET /v2/tickers/{symbol}` — Real-time tickers, mark prices, 24h volume, open interest.
- `GET /v2/history/candles` — Historical OHLCV candles with pagination & smaller-timeframe aggregation fallback.
- `wss://socket.india.delta.exchange` / `wss://socket.delta.exchange` — Real-time `v2/ticker` & `candlestick_{resolution}` WebSocket streams with exponential backoff reconnection.

## 3. Gemini AI Integration (Firebase AI Logic)
- Uses `Firebase.ai` with `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) and automatic failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, 35s timeout) on transient timeouts/429/503 errors.
- Enforces strict JSON schema via `Schema.obj(...)` and validates all outputs in `GeminiResponseValidator` to reject malformed payloads, hallucinated detections, or invented numeric levels.
- Protected via `configureAppCheck(this, intent)` in `MainActivity.onCreate()`.

## 4. Secure Backend Deployment (Cloud Run)
```bash
cd backend
npm install
npm run build
gcloud secrets create delta-api-key --data-file=-
gcloud secrets create delta-api-secret --data-file=-
gcloud secrets create backend-session-token --data-file=-
gcloud run deploy blaak-seek-backend \
  --source . \
  --region asia-northeast1 \
  --allow-unauthenticated \
  --set-secrets="DELTA_API_KEY=delta-api-key:latest,DELTA_API_SECRET=delta-api-secret:latest,BACKEND_SESSION_TOKEN=backend-session-token:latest"
```
Configure the resulting `https://...run.app` URL and Bearer session token in **Home -> API & Security** (stored encrypted via `AndroidKeyStore` AES-256-GCM).

## 5. Android Build & Testing Instructions
```bash
# Run JVM unit & Robolectric tests
gradle :app:testDebugUnitTest

# Build debug APK
gradle :app:assembleDebug
```

## 6. Implemented vs Unimplemented / Limitations Ledger
| Capability | Status | Notes |
|---|---|---|
| Delta Exchange public products, tickers, candles, WebSocket | **Implemented** | Supports India & Global regions, retry/backoff, Room offline cache |
| Deterministic causal ICT engine (Swings, MSS, CHOCH, BOS, Displacement, BSL/SSL/EQH/EQL, PDH/PWH, FVG/IFVG, OB/Breaker/Mitigation/Rejection, P/D, Sessions) | **Implemented** | Records confirmation timestamps; zero repainting |
| Multi-Timeframe Engine (HTF/MTF/LTF + `NO_CLEAR_SETUP`) | **Implemented** | Surfaces conflicts without forcing bias |
| Gemini AI Structured Interpretation (`Firebase.ai`) | **Implemented** | App Check gated + strict JSON schema validator |
| Risk Calculator (Margin, Notional, Contract Multiplier, Fees, Slippage, Approx Liq) | **Implemented** | Uses fetched Delta `contract_value` & `tick_size` |
| Historical Backtester (Chronological, In/Out-of-Sample, Walk-Forward, Sensitivity) | **Implemented** | Conservative SL-first intra-bar rule; warns on small sample (<30) |
| Simulated Paper Trading & Trade Journal (with Photo Picker) | **Implemented** | Clearly labeled `SIMULATED`; Room persisted |
| Live Exchange Order Placement | **Intentionally Unimplemented** | Analysis-only policy; private routes restricted to read-only backend |
| Additional Exchange Adapters (Binance/Bybit/CME) | **Extensible Interface Ready** | Implement `ExchangeMarketDataProvider` |
