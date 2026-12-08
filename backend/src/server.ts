import crypto from 'node:crypto';
import express, { NextFunction, Request, Response } from 'express';
import rateLimit from 'express-rate-limit';
import helmet from 'helmet';
import cors from 'cors';
import { z } from 'zod';

const app = express();
const PORT = Number(process.env.PORT ?? 8080);
const DELTA_BASE_URL = process.env.DELTA_BASE_URL ?? 'https://api.india.delta.exchange';
const DELTA_API_KEY = process.env.DELTA_API_KEY ?? '';
const DELTA_API_SECRET = process.env.DELTA_API_SECRET ?? '';
const SESSION_TOKEN = process.env.BACKEND_SESSION_TOKEN ?? '';

app.use(helmet());
app.use(cors({ origin: false }));
app.use(express.json({ limit: '512kb' }));

const limiter = rateLimit({
  windowMs: 60_000,
  max: 60,
  standardHeaders: true,
  legacyHeaders: false
});
app.use(limiter);

function requireAuth(req: Request, res: Response, next: NextFunction): void {
  if (!SESSION_TOKEN) {
    res.status(503).json({ error: 'Private backend session token not configured on server.' });
    return;
  }
  const authHeader = req.header('authorization') ?? '';
  const provided = authHeader.startsWith('Bearer ') ? authHeader.slice(7) : '';
  const expectedBuf = Buffer.from(SESSION_TOKEN, 'utf8');
  const providedBuf = Buffer.from(provided, 'utf8');
  if (expectedBuf.length !== providedBuf.length || !crypto.timingSafeEqual(expectedBuf, providedBuf)) {
    res.status(401).json({ error: 'Unauthorized session token.' });
    return;
  }
  next();
}

/**
 * Delta Exchange v2 HMAC-SHA256 request signing for read-only private endpoints.
 * Live order placement routes are intentionally omitted (analysis-only policy).
 */
function signDeltaRequest(method: string, pathWithQuery: string, body = ''): Record<string, string> {
  const timestamp = Math.floor(Date.now() / 1000).toString();
  const prehash = `${method.toUpperCase()}${timestamp}${pathWithQuery}${body}`;
  const signature = crypto
    .createHmac('sha256', DELTA_API_SECRET)
    .update(prehash)
    .digest('hex');

  return {
    'api-key': DELTA_API_KEY,
    timestamp,
    signature,
    'Content-Type': 'application/json'
  };
}

app.get('/health', (_req: Request, res: Response) => {
  res.json({
    status: 'ok',
    service: 'blaak-seek-ai-backend',
    mode: DELTA_API_KEY ? 'private-read-enabled' : 'public-relay',
    orderExecutionEnabled: false,
    utcTime: new Date().toISOString()
  });
});

const candlesQuerySchema = z.object({
  symbol: z.string().min(2).max(40),
  resolution: z.enum(['1m', '3m', '5m', '15m', '30m', '1h', '2h', '4h', '1d', '1w']),
  start: z.coerce.number().int().positive(),
  end: z.coerce.number().int().positive()
});

app.get('/api/v1/market/candles', async (req: Request, res: Response) => {
  const parsed = candlesQuerySchema.safeParse(req.query);
  if (!parsed.success) {
    res.status(400).json({ error: 'Invalid query parameters', details: parsed.error.flatten() });
    return;
  }
  const { symbol, resolution, start, end } = parsed.data;
  const qs = new URLSearchParams({
    symbol,
    resolution,
    start: String(start),
    end: String(end)
  });
  const upstream = await fetch(`${DELTA_BASE_URL}/v2/history/candles?${qs.toString()}`);
  const payload = await upstream.json();
  res.status(upstream.status).json(payload);
});

// Read-only account balance proxy (analysis-only; never exposes Delta secret to mobile client)
app.get('/api/v1/private/balances', requireAuth, async (_req: Request, res: Response) => {
  if (!DELTA_API_KEY || !DELTA_API_SECRET) {
    res.status(503).json({ error: 'Read-only Delta credentials are not configured in server secrets.' });
    return;
  }
  const path = '/v2/wallet/balances';
  const headers = signDeltaRequest('GET', path);
  const upstream = await fetch(`${DELTA_BASE_URL}${path}`, { headers });
  const payload = await upstream.json();
  res.status(upstream.status).json(payload);
});

app.listen(PORT, () => {
  console.log(`Blaak Seek AI secure backend listening on port ${PORT} (analysis-only mode)`);
});
