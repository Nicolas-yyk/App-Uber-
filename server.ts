import express from 'express';
import dotenv from 'dotenv';
import path from 'path';
import { fileURLToPath } from 'url';
import { GoogleGenAI } from '@google/genai';

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || 3000;
const app = express();

app.use(express.json({ limit: '8mb' }));

// Shared server-side Gemini client
const ai = new GoogleGenAI({
  apiKey: process.env.GEMINI_API_KEY,
  httpOptions: { headers: { 'User-Agent': 'aistudio-build' } },
});

interface ParsedOffer {
  platform: 'uber' | '99' | 'indrive' | 'particular' | 'outro';
  fare: number;
  tripDistanceKm: number;
  pickupDistanceKm: number;
  tripDurationMin: number;
  pickupDurationMin: number;
  origin: string;
  destination: string;
  passengerRating: number;
  passengerRidesCount: number;
  paymentMethod: string;
  surgeMultiplier: number;
  bonusNote: string;
  notes: string;
}

const ALLOWED_IMAGE_MIME_TYPES = new Set([
  'image/png',
  'image/jpeg',
  'image/webp',
  'image/heic',
  'image/heif',
]);

app.post('/api/analyze-offer', async (req, res) => {
  try {
    const { imageBase64, mimeType } = req.body ?? {};

    if (!imageBase64 || typeof imageBase64 !== 'string') {
      res.status(400).json({ error: 'Envie uma captura de tela válida.' });
      return;
    }

    const cleanMime = typeof mimeType === 'string' && ALLOWED_IMAGE_MIME_TYPES.has(mimeType)
      ? mimeType
      : 'image/jpeg';

    const cleanBase64 = imageBase64.replace(/^data:image\/[a-zA-Z0-9+.-]+;base64,/, '');
    if (cleanBase64.length > 10_000_000) {
      res.status(413).json({ error: 'Imagem muito grande. Tente uma captura menor.' });
      return;
    }

    if (!process.env.GEMINI_API_KEY) {
      res.status(503).json({
        error: 'Chave da API Gemini não configurada no painel Settings > Secrets.',
      });
      return;
    }

    const interaction = await ai.interactions.create({
      model: 'gemini-helium',
      system_instruction:
        'Você é um extrator preciso de ofertas de corridas de aplicativos brasileiros (Uber, 99, inDrive). ' +
        'Analise a captura de tela e extraia os valores numéricos exatos em reais (R$), quilômetros (km) e minutos (min). ' +
        'Separe claramente a distância/tempo até o embarque (pickup) da distância/tempo da viagem (trip). ' +
        'Se aparecer um card de oferta da 99 ou Uber (ex: "7 min (2,2 km)" seguido de "25 min (12 km)"), o primeiro é pickup e o segundo é trip. ' +
        'Converta sempre distâncias em metros para km (ex: "940 m" = 0.94, "574 m" = 0.574, "427 m" = 0.427). ' +
        'No inDrive, use o valor do botão "Aceitar por R$ X" (ignore os botões de contraproposta em "Ofereça sua tarifa"). ' +
        'Se algum campo não aparecer na imagem, use 0 para números opcionais e string vazia para textos. ' +
        'Ignore eventuais barras flutuantes de terceiros sobrepostas e leia diretamente o cartão de oferta do app. ' +
        'Responda apenas no formato JSON solicitado, em português do Brasil.',
      input: [
        {
          type: 'image',
          mime_type: cleanMime,
          data: cleanBase64,
        },
        {
          type: 'text',
          text:
            'Extraia desta oferta de corrida: aplicativo (uber, 99, indrive, particular ou outro), ' +
            'valor total da corrida (fare em R$), distância da viagem (tripDistanceKm), distância até o passageiro (pickupDistanceKm), ' +
            'tempo da viagem (tripDurationMin), tempo até o passageiro (pickupDurationMin), origem/bairro de embarque (origin), ' +
            'destino/bairro final (destination), nota do passageiro (passengerRating de 0 a 5), ' +
            'quantidade de corridas do passageiro (passengerRidesCount), forma de pagamento (paymentMethod, ex: Dinheiro, Cartão, App), ' +
            'multiplicador dinâmico (surgeMultiplier, ex: 1.1 ou 0 se não houver), bônus/espera longa (bonusNote) e observações curtas (notes).',
        },
      ],
      generation_config: {
        thinking_level: 'low',
      },
      response_format: {
        type: 'text',
        mime_type: 'application/json',
        schema: {
          type: 'object',
          properties: {
            platform: {
              type: 'string',
              enum: ['uber', '99', 'indrive', 'particular', 'outro'],
            },
            fare: { type: 'number' },
            tripDistanceKm: { type: 'number' },
            pickupDistanceKm: { type: 'number' },
            tripDurationMin: { type: 'number' },
            pickupDurationMin: { type: 'number' },
            origin: { type: 'string' },
            destination: { type: 'string' },
            passengerRating: { type: 'number' },
            passengerRidesCount: { type: 'number' },
            paymentMethod: { type: 'string' },
            surgeMultiplier: { type: 'number' },
            bonusNote: { type: 'string' },
            notes: { type: 'string' },
          },
          required: [
            'platform',
            'fare',
            'tripDistanceKm',
            'pickupDistanceKm',
            'tripDurationMin',
            'pickupDurationMin',
            'origin',
            'destination',
            'passengerRating',
            'passengerRidesCount',
            'paymentMethod',
            'surgeMultiplier',
            'bonusNote',
            'notes',
          ],
        },
      },
      store: false,
    });

    const rawText = interaction.output_text?.trim();
    if (!rawText) {
      res.status(502).json({ error: 'Não foi possível interpretar a captura de tela.' });
      return;
    }

    const parsed = JSON.parse(rawText) as ParsedOffer;
    const validPlatforms = new Set(['uber', '99', 'indrive', 'particular', 'outro']);

    const sanitized: ParsedOffer = {
      platform: validPlatforms.has(parsed.platform) ? parsed.platform : 'uber',
      fare: Math.max(0, Math.min(10000, Number(parsed.fare) || 0)),
      tripDistanceKm: Math.max(0, Math.min(1000, Number(parsed.tripDistanceKm) || 0)),
      pickupDistanceKm: Math.max(0, Math.min(200, Number(parsed.pickupDistanceKm) || 0)),
      tripDurationMin: Math.max(0, Math.min(1440, Number(parsed.tripDurationMin) || 0)),
      pickupDurationMin: Math.max(0, Math.min(180, Number(parsed.pickupDurationMin) || 0)),
      origin: String(parsed.origin ?? '').slice(0, 120),
      destination: String(parsed.destination ?? '').slice(0, 120),
      passengerRating: Math.max(0, Math.min(5, Number(parsed.passengerRating) || 0)),
      passengerRidesCount: Math.max(0, Math.min(100000, Math.round(Number(parsed.passengerRidesCount) || 0))),
      paymentMethod: String(parsed.paymentMethod ?? '').slice(0, 40),
      surgeMultiplier: Math.max(0, Math.min(10, Number(parsed.surgeMultiplier) || 0)),
      bonusNote: String(parsed.bonusNote ?? '').slice(0, 120),
      notes: String(parsed.notes ?? '').slice(0, 240),
    };

    res.json({ offer: sanitized });
  } catch (err: unknown) {
    console.error('Error analyzing ride offer screenshot:', err);
    const message = err instanceof Error ? err.message : 'Erro interno ao analisar imagem.';
    if (message.includes('API_KEY_INVALID') || message.includes('PERMISSION_DENIED')) {
      res.status(403).json({ error: 'Verifique a chave da API Gemini em Settings > Secrets.' });
      return;
    }
    if (message.includes('RESOURCE_EXHAUSTED') || message.includes('429')) {
      res.status(429).json({ error: 'Limite temporário de leituras atingido. Tente novamente em instantes.' });
      return;
    }
    res.status(500).json({ error: 'Não foi possível ler a captura de tela. Confira a nitidez da imagem.' });
  }
});

app.get('/api/health', (_req, res) => {
  res.json({ status: 'ok' });
});

async function startServer() {
  if (process.env.NODE_ENV === 'production') {
    const distDir = path.resolve(__dirname);
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`RotaLucro server listening on port ${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
