import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Camera,
  Check,
  Download,
  ExternalLink,
  ImagePlus,
  Loader2,
  MonitorUp,
  Navigation,
  PictureInPicture2,
  Save,
  Square,
  Volume2,
  VolumeX,
  X,
  AlertTriangle,
  ScanLine,
} from 'lucide-react';
import type {
  DriverProfile,
  ExtraOfferMeta,
  OfferEvaluation,
  RidePlatform,
  RideRecord,
  RideSource,
  RideStatus,
} from '../types/models';
import {
  evaluateRideOffer,
  formatCompactDuration,
  formatCurrency,
  formatNumber,
  PLATFORM_LABELS,
  todayISODate,
} from '../lib/calculations';
import { announceOffer } from '../lib/audio';
import { buildMapRouteUrl, buildMapSearchUrl, QUICK_MAP_SHORTCUTS } from '../lib/maps';
import { compressImageToDataUrl, saveScreenshotLocal } from '../lib/screenshotStore';
import { createId } from '../lib/db';
import { GiguBar } from './GiguBar';

interface CopilotViewProps {
  profile: DriverProfile;
  effectiveCostPerKm: number;
  isAutoCostActive: boolean;
  onSaveRide: (
    payload: Omit<RideRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>,
    customId?: string,
  ) => Promise<void>;
  onToggleVoice: () => Promise<void>;
}

const PRESET_OFFERS: {
  label: string;
  platform: RidePlatform;
  fare: string;
  tripKm: string;
  pickupKm: string;
  tripMin: string;
  pickupMin: string;
  rating: string;
  origin: string;
  destination: string;
  meta?: ExtraOfferMeta;
}[] = [
  {
    label: 'Exemplo 99 (foto)',
    platform: '99',
    fare: '23.40',
    tripKm: '12',
    pickupKm: '2.2',
    tripMin: '25',
    pickupMin: '7',
    rating: '5.00',
    origin: 'Av. Monte Castelo, 36 - Monte Castelo',
    destination: 'Rua Rubro Negro, 501 - Aero Rancho',
    meta: {
      paymentMethod: 'Dinheiro',
      surgeMultiplier: 1.1,
      bonusNote: 'R$ 4,06 por espera longa incl.',
      passengerRidesCount: 44,
    },
  },
  {
    label: 'Exemplo verde',
    platform: 'uber',
    fare: '28.50',
    tripKm: '9.2',
    pickupKm: '1.1',
    tripMin: '22',
    pickupMin: '4',
    rating: '4.92',
    origin: 'Av. Paulista, 1500',
    destination: 'Aeroporto de Congonhas',
    meta: {
      paymentMethod: 'App',
      surgeMultiplier: 1.3,
      passengerRidesCount: 128,
    },
  },
  {
    label: 'Exemplo vermelho',
    platform: 'uber',
    fare: '11.40',
    tripKm: '8.2',
    pickupKm: '2.5',
    tripMin: '26',
    pickupMin: '8',
    rating: '4.45',
    origin: 'Centro',
    destination: 'Tatuapé',
    meta: {
      paymentMethod: 'Dinheiro',
      passengerRidesCount: 6,
    },
  },
];

interface DocPipWindow {
  document: Document;
  addEventListener: (event: string, cb: () => void) => void;
  close: () => void;
  closed: boolean;
}

interface DocPipAPI {
  requestWindow: (opts: { width: number; height: number }) => Promise<DocPipWindow>;
}

function getDocPip(): DocPipAPI | null {
  if (typeof window === 'undefined') return null;
  const api = (window as unknown as { documentPictureInPicture?: DocPipAPI }).documentPictureInPicture;
  return api ?? null;
}

function parseDec(val: string): number {
  const normalized = val.replace(/\./g, '').replace(',', '.');
  const n = Number(val.includes(',') && val.includes('.') ? normalized : val.replace(',', '.'));
  return Number.isFinite(n) && n >= 0 ? n : 0;
}

function renderPipContent(
  win: DocPipWindow,
  evaluation: OfferEvaluation | null,
  platform: RidePlatform,
  extraMeta: ExtraOfferMeta | undefined,
) {
  const doc = win.document;
  doc.body.style.margin = '0';
  doc.body.style.padding = '10px';
  doc.body.style.background = '#0B0F14';
  doc.body.style.fontFamily = "'DM Sans', system-ui, -apple-system, sans-serif";
  doc.body.style.color = '#FFFFFF';
  doc.body.replaceChildren();

  const card = doc.createElement('div');
  const borderColor = !evaluation
    ? '#232E3E'
    : evaluation.rating === 'green'
      ? '#10B981'
      : evaluation.rating === 'yellow'
        ? '#FBBF24'
        : '#EF4444';
  card.style.cssText =
    `background:#101815;border:2px solid ${borderColor};border-radius:14px;padding:10px 12px;` +
    'box-sizing:border-box;width:100%;';

  if (!evaluation) {
    const empty = doc.createElement('div');
    empty.style.cssText = 'font-size:12px;color:#CBD5E1;text-align:center;padding:16px 6px;';
    empty.textContent = 'Aguardando leitura da oferta Uber / 99...';
    card.appendChild(empty);
    doc.body.appendChild(card);
    return;
  }

  const colorHex = (c: 'green' | 'yellow' | 'red' | 'neutral') =>
    c === 'green' ? '#10B981' : c === 'yellow' ? '#FBBF24' : c === 'red' ? '#EF4444' : '#64748B';

  const grid = doc.createElement('div');
  grid.style.cssText = 'display:grid;grid-template-columns:repeat(4,1fr);gap:8px;';

  const items: { label: string; val: string; c: 'green' | 'yellow' | 'red' | 'neutral' }[] = [
    { label: 'R$/Km', val: formatNumber(evaluation.pricePerKm, 2), c: evaluation.metricRatings.km },
    { label: 'R$/Hora', val: formatNumber(evaluation.pricePerHour, 2), c: evaluation.metricRatings.hour },
    {
      label: 'Nota',
      val: evaluation.passengerRatingValue > 0 ? formatNumber(evaluation.passengerRatingValue, 2) : '—',
      c: evaluation.metricRatings.rating,
    },
    { label: 'R$/Min', val: formatNumber(evaluation.pricePerMin, 2), c: evaluation.metricRatings.min },
  ];

  for (const item of items) {
    const cell = doc.createElement('div');
    const lbl = doc.createElement('div');
    lbl.style.cssText = 'font-size:10px;color:#CBD5E1;margin-bottom:4px;';
    lbl.textContent = item.label;

    const row = doc.createElement('div');
    row.style.cssText = 'display:flex;align-items:center;gap:5px;';

    const bar = doc.createElement('span');
    bar.style.cssText = `width:4px;height:22px;border-radius:999px;background:${colorHex(item.c)};display:inline-block;flex-shrink:0;`;

    const num = doc.createElement('span');
    num.style.cssText =
      "font-family:'JetBrains Mono',ui-monospace,monospace;font-size:15px;font-weight:800;font-variant-numeric:tabular-nums;";
    num.textContent = item.val;

    row.appendChild(bar);
    row.appendChild(num);
    cell.appendChild(lbl);
    cell.appendChild(row);
    grid.appendChild(cell);
  }

  const footer = doc.createElement('div');
  footer.style.cssText =
    'margin-top:8px;padding-top:6px;border-top:1px solid rgba(255,255,255,0.12);' +
    'display:flex;align-items:center;justify-content:space-between;font-size:11px;gap:6px;';

  const left = doc.createElement('div');
  left.style.cssText = 'display:flex;align-items:center;gap:6px;';
  const badge = doc.createElement('span');
  badge.style.cssText =
    `padding:1px 5px;border-radius:4px;font-weight:800;font-size:10px;color:#0B0F14;` +
    `background:${platform === '99' ? '#FBBF24' : platform === 'indrive' ? '#A3E635' : '#FFFFFF'};`;
  badge.textContent = PLATFORM_LABELS[platform];

  const meta = doc.createElement('span');
  meta.style.cssText = "font-family:'JetBrains Mono',ui-monospace,monospace;font-weight:700;";
  meta.textContent = `${formatCompactDuration(evaluation.totalDurationMin)} • ${formatNumber(evaluation.totalDistanceKm, 1)}km`;

  left.appendChild(badge);
  left.appendChild(meta);

  const right = doc.createElement('span');
  right.style.cssText = 'font-weight:700;color:#6EE7B7;font-size:11px;';
  right.textContent = `${evaluation.verdictLabel} (${formatCurrency(evaluation.netProfit)})`;
  if (extraMeta?.surgeMultiplier && extraMeta.surgeMultiplier > 1) {
    right.textContent = `${formatNumber(extraMeta.surgeMultiplier, 1)}x · ${formatCurrency(evaluation.netProfit)}`;
  }

  footer.appendChild(left);
  footer.appendChild(right);
  card.appendChild(grid);
  card.appendChild(footer);
  doc.body.appendChild(card);
}

export function CopilotView({
  profile,
  effectiveCostPerKm,
  isAutoCostActive,
  onSaveRide,
  onToggleVoice,
}: CopilotViewProps) {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const pipWindowRef = useRef<DocPipWindow | null>(null);
  const lastSignatureRef = useRef<string>('');
  const scanTimerRef = useRef<number | null>(null);

  const [platform, setPlatform] = useState<RidePlatform>('99');
  const [fare, setFare] = useState('23.40');
  const [tripKm, setTripKm] = useState('12');
  const [pickupKm, setPickupKm] = useState('2.2');
  const [tripMin, setTripMin] = useState('25');
  const [pickupMin, setPickupMin] = useState('7');
  const [passengerRating, setPassengerRating] = useState('5.00');
  const [origin, setOrigin] = useState('Av. Monte Castelo, 36 - Monte Castelo');
  const [destination, setDestination] = useState('Rua Rubro Negro, 501 - Aero Rancho');
  const [notes, setNotes] = useState('');
  const [extraMeta, setExtraMeta] = useState<ExtraOfferMeta>({
    paymentMethod: 'Dinheiro',
    surgeMultiplier: 1.1,
    bonusNote: 'R$ 4,06 por espera longa incl.',
    passengerRidesCount: 44,
  });
  const [source, setSource] = useState<RideSource>('copilot');

  const [screenshotPreview, setScreenshotPreview] = useState<string | null>(null);
  const [analyzing, setAnalyzing] = useState(false);
  const [analyzeError, setAnalyzeError] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);

  // Live screen capture & PiP state
  const [screenActive, setScreenActive] = useState(false);
  const [autoScan, setAutoScan] = useState(true);
  const [lastScanTime, setLastScanTime] = useState<string | null>(null);
  const [pipActive, setPipActive] = useState(false);

  const pipSupported = Boolean(getDocPip());
  const screenShareSupported =
    typeof navigator !== 'undefined' &&
    Boolean(navigator.mediaDevices && typeof navigator.mediaDevices.getDisplayMedia === 'function');

  const fareNum = parseDec(fare);
  const tripKmNum = parseDec(tripKm);
  const pickupKmNum = parseDec(pickupKm);
  const tripMinNum = parseDec(tripMin);
  const pickupMinNum = parseDec(pickupMin);
  const ratingNum = parseDec(passengerRating);

  const hasEnoughData = fareNum > 0 && (tripKmNum > 0 || pickupKmNum > 0) && (tripMinNum > 0 || pickupMinNum > 0);

  const evaluation = useMemo(() => {
    if (!hasEnoughData) return null;
    return evaluateRideOffer(
      {
        fare: fareNum,
        tripDistanceKm: tripKmNum,
        pickupDistanceKm: pickupKmNum,
        tripDurationMin: tripMinNum,
        pickupDurationMin: pickupMinNum,
        passengerRating: ratingNum,
      },
      profile,
      effectiveCostPerKm,
    );
  }, [hasEnoughData, fareNum, tripKmNum, pickupKmNum, tripMinNum, pickupMinNum, ratingNum, profile, effectiveCostPerKm]);

  // Keep Document PiP mini-window synchronized
  useEffect(() => {
    if (pipWindowRef.current && !pipWindowRef.current.closed) {
      renderPipContent(pipWindowRef.current, evaluation, platform, extraMeta);
    }
  }, [evaluation, platform, extraMeta]);

  const handleOpenPip = useCallback(async () => {
    const pip = getDocPip();
    if (!pip) return;
    if (pipWindowRef.current && !pipWindowRef.current.closed) {
      pipWindowRef.current.close();
      pipWindowRef.current = null;
      setPipActive(false);
      return;
    }
    try {
      const win = await pip.requestWindow({ width: 356, height: 132 });
      pipWindowRef.current = win;
      setPipActive(true);
      renderPipContent(win, evaluation, platform, extraMeta);
      win.addEventListener('pagehide', () => {
        pipWindowRef.current = null;
        setPipActive(false);
      });
    } catch {
      setAnalyzeError('Não foi possível abrir a janela flutuante neste navegador.');
    }
  }, [evaluation, platform, extraMeta]);

  const sendImageForAnalysis = useCallback(
    async (dataUrl: string, fromAutoScan = false) => {
      setAnalyzeError(null);
      if (!fromAutoScan) setFeedback(null);
      setAnalyzing(true);
      try {
        const res = await fetch('/api/analyze-offer', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            imageBase64: dataUrl,
            mimeType: 'image/jpeg',
          }),
        });
        const data = await res.json();
        if (!res.ok) {
          throw new Error(data.error || 'Falha ao analisar a captura de tela.');
        }

        const offer = data.offer;
        if (!offer) return;

        const fareFound = Number(offer.fare) || 0;
        const tKm = Number(offer.tripDistanceKm) || 0;
        const pKm = Number(offer.pickupDistanceKm) || 0;
        const tMin = Number(offer.tripDurationMin) || 0;
        const pMin = Number(offer.pickupDurationMin) || 0;

        if (fareFound <= 0 || (tKm <= 0 && pKm <= 0) || (tMin <= 0 && pMin <= 0)) {
          if (!fromAutoScan) {
            setAnalyzeError('Alguns números não ficaram nítidos na imagem. Complete os campos manualmente.');
          }
          return;
        }

        const signature = `${offer.platform}|${fareFound.toFixed(2)}|${tKm}|${pKm}|${tMin}|${pMin}`;
        const isNewOffer = signature !== lastSignatureRef.current;
        lastSignatureRef.current = signature;

        setPlatform(offer.platform || 'uber');
        setFare(String(fareFound));
        setTripKm(tKm > 0 ? String(tKm) : '');
        setPickupKm(pKm > 0 ? String(pKm) : '');
        setTripMin(tMin > 0 ? String(tMin) : '');
        setPickupMin(pMin > 0 ? String(pMin) : '');
        setPassengerRating(offer.passengerRating > 0 ? String(offer.passengerRating) : '');
        setOrigin(offer.origin || '');
        setDestination(offer.destination || '');
        setNotes(offer.notes || '');
        setExtraMeta({
          paymentMethod: offer.paymentMethod || '',
          surgeMultiplier: Number(offer.surgeMultiplier) || 0,
          bonusNote: offer.bonusNote || '',
          passengerRidesCount: Number(offer.passengerRidesCount) || 0,
        });
        setSource('screenshot');
        setLastScanTime(
          new Date().toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
        );

        if (!fromAutoScan || isNewOffer) {
          const evalResult = evaluateRideOffer(
            {
              fare: fareFound,
              tripDistanceKm: tKm,
              pickupDistanceKm: pKm,
              tripDurationMin: tMin,
              pickupDurationMin: pMin,
              passengerRating: Number(offer.passengerRating) || 0,
            },
            profile,
            effectiveCostPerKm,
          );
          announceOffer(evalResult, {
            voiceEnabled: profile.voiceEnabled,
            chimeEnabled: profile.chimeEnabled,
            voiceRate: profile.voiceRate,
          });
          setFeedback(
            fromAutoScan
              ? 'Nova oferta detectada na tela! Barra e alerta de voz atualizados.'
              : 'Captura analisada! Confira os valores antes de salvar no histórico.',
          );
        }
      } catch (err) {
        if (!fromAutoScan) {
          setAnalyzeError(err instanceof Error ? err.message : 'Erro ao ler imagem.');
        }
      } finally {
        setAnalyzing(false);
      }
    },
    [profile, effectiveCostPerKm],
  );

  const handleAnalyzeFile = useCallback(
    async (file: File) => {
      if (!file.type.startsWith('image/')) {
        setAnalyzeError('Selecione um arquivo de imagem (PNG, JPG ou WebP).');
        return;
      }
      const compressed = await compressImageToDataUrl(file, 1024, 0.78);
      setScreenshotPreview(compressed);
      await sendImageForAnalysis(compressed, false);
    },
    [sendImageForAnalysis],
  );

  const captureScreenFrame = useCallback(
    async (fromAutoScan = false) => {
      const video = videoRef.current;
      if (!video || video.readyState < 2) return;
      const w = Math.min(1024, video.videoWidth || 720);
      const scale = video.videoWidth > 0 ? w / video.videoWidth : 1;
      const h = Math.max(1, Math.round((video.videoHeight || 1280) * scale));
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(video, 0, 0, w, h);
      const dataUrl = canvas.toDataURL('image/jpeg', 0.74);
      setScreenshotPreview(dataUrl);
      await sendImageForAnalysis(dataUrl, fromAutoScan);
    },
    [sendImageForAnalysis],
  );

  const stopScreenMonitor = useCallback(() => {
    if (scanTimerRef.current !== null) {
      window.clearInterval(scanTimerRef.current);
      scanTimerRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setScreenActive(false);
  }, []);

  const startScreenMonitor = useCallback(async () => {
    if (!screenShareSupported) {
      setAnalyzeError('Este navegador não suporta captura de tela ao vivo. Use o envio de print ou câmera.');
      return;
    }
    setAnalyzeError(null);
    try {
      const stream = await navigator.mediaDevices.getDisplayMedia({
        video: { frameRate: 2 },
        audio: false,
      });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play();
      }
      setScreenActive(true);
      lastSignatureRef.current = '';
      stream.getVideoTracks()[0]?.addEventListener('ended', () => {
        stopScreenMonitor();
      });
      // Initial scan right after sharing starts
      window.setTimeout(() => {
        void captureScreenFrame(true);
      }, 900);
    } catch {
      setAnalyzeError('Compartilhamento de tela cancelado ou não autorizado.');
    }
  }, [screenShareSupported, stopScreenMonitor, captureScreenFrame]);

  // Auto-scan loop when live screen sharing is active
  useEffect(() => {
    if (!screenActive || !autoScan) {
      if (scanTimerRef.current !== null) {
        window.clearInterval(scanTimerRef.current);
        scanTimerRef.current = null;
      }
      return;
    }
    scanTimerRef.current = window.setInterval(() => {
      void captureScreenFrame(true);
    }, 6500);
    return () => {
      if (scanTimerRef.current !== null) {
        window.clearInterval(scanTimerRef.current);
        scanTimerRef.current = null;
      }
    };
  }, [screenActive, autoScan, captureScreenFrame]);

  // Cleanup screen stream & PiP on unmount
  useEffect(() => {
    return () => {
      stopScreenMonitor();
      if (pipWindowRef.current && !pipWindowRef.current.closed) {
        pipWindowRef.current.close();
      }
    };
  }, [stopScreenMonitor]);

  // Support Ctrl+V / paste screenshot directly inside Copilot
  useEffect(() => {
    const onPaste = (e: ClipboardEvent) => {
      const items = e.clipboardData?.items;
      if (!items) return;
      for (const item of items) {
        if (item.type.startsWith('image/')) {
          const blob = item.getAsFile();
          if (blob) {
            e.preventDefault();
            void handleAnalyzeFile(blob);
            break;
          }
        }
      }
    };
    window.addEventListener('paste', onPaste);
    return () => window.removeEventListener('paste', onPaste);
  }, [handleAnalyzeFile]);

  const applyPreset = (preset: (typeof PRESET_OFFERS)[number]) => {
    setPlatform(preset.platform);
    setFare(preset.fare);
    setTripKm(preset.tripKm);
    setPickupKm(preset.pickupKm);
    setTripMin(preset.tripMin);
    setPickupMin(preset.pickupMin);
    setPassengerRating(preset.rating);
    setOrigin(preset.origin);
    setDestination(preset.destination);
    setExtraMeta(preset.meta ?? {});
    setNotes('');
    setSource('copilot');
    setAnalyzeError(null);
    setFeedback(null);

    const evalResult = evaluateRideOffer(
      {
        fare: Number(preset.fare),
        tripDistanceKm: Number(preset.tripKm),
        pickupDistanceKm: Number(preset.pickupKm),
        tripDurationMin: Number(preset.tripMin),
        pickupDurationMin: Number(preset.pickupMin),
        passengerRating: Number(preset.rating),
      },
      profile,
      effectiveCostPerKm,
    );
    announceOffer(evalResult, {
      voiceEnabled: profile.voiceEnabled,
      chimeEnabled: profile.chimeEnabled,
      voiceRate: profile.voiceRate,
    });
  };

  const handleClear = () => {
    setFare('');
    setTripKm('');
    setPickupKm('');
    setTripMin('');
    setPickupMin('');
    setPassengerRating('');
    setOrigin('');
    setDestination('');
    setNotes('');
    setExtraMeta({});
    setScreenshotPreview(null);
    setAnalyzeError(null);
    setFeedback(null);
    setSource('copilot');
    lastSignatureRef.current = '';
  };

  const handleSave = async (status: RideStatus) => {
    if (!evaluation) return;
    setSaving(true);
    setFeedback(null);
    try {
      const rideId = createId('ride');
      const hasShot = Boolean(screenshotPreview);
      if (screenshotPreview) {
        await saveScreenshotLocal(rideId, screenshotPreview);
      }

      const extraNotes = [
        notes.trim(),
        extraMeta.paymentMethod ? `Pagto: ${extraMeta.paymentMethod}` : '',
        extraMeta.surgeMultiplier && extraMeta.surgeMultiplier > 1
          ? `Dinâmica ${formatNumber(extraMeta.surgeMultiplier, 1)}x`
          : '',
        extraMeta.bonusNote ?? '',
      ]
        .filter(Boolean)
        .join(' · ')
        .slice(0, 300);

      await onSaveRide(
        {
          platform,
          date: todayISODate(),
          fare: fareNum,
          tip: 0,
          tripDistanceKm: Math.max(0.1, tripKmNum),
          pickupDistanceKm: pickupKmNum,
          tripDurationMin: Math.max(1, Math.round(tripMinNum || pickupMinNum)),
          pickupDurationMin: Math.round(pickupMinNum),
          costPerKmUsed: effectiveCostPerKm,
          netProfit: evaluation.netProfit,
          pricePerKm: evaluation.pricePerKm,
          pricePerHour: evaluation.pricePerHour,
          rating: evaluation.rating,
          status,
          origin,
          destination,
          passengerRating: ratingNum,
          notes: extraNotes,
          hasLocalScreenshot: hasShot,
          source,
        },
        rideId,
      );

      setFeedback(
        status === 'rejected'
          ? 'Oferta recusada salva no histórico para análise.'
          : 'Corrida salva no seu histórico e somada ao painel.',
      );
      setScreenshotPreview(null);
    } finally {
      setSaving(false);
    }
  };

  const semaphoreSurface = !evaluation
    ? 'border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23]'
    : evaluation.rating === 'green'
      ? 'border-emerald-500/40 bg-emerald-50 dark:bg-emerald-950/30'
      : evaluation.rating === 'yellow'
        ? 'border-amber-500/40 bg-amber-50 dark:bg-amber-950/25'
        : 'border-red-500/40 bg-red-50 dark:bg-red-950/30';

  const semaphoreText = !evaluation
    ? 'text-slate-900 dark:text-white'
    : evaluation.rating === 'green'
      ? 'text-emerald-700 dark:text-emerald-400'
      : evaluation.rating === 'yellow'
        ? 'text-amber-700 dark:text-amber-400'
        : 'text-red-700 dark:text-red-400';

  const mapUrl = buildMapRouteUrl(origin, destination, profile.preferredMapApp);

  return (
    <div className="space-y-6">
      {/* Hidden video element for live display capture */}
      <video ref={videoRef} muted playsInline className="hidden" />

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Modo copiloto
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            Metas: verde ≥ <span className="font-mono-num">{formatCurrency(profile.greenMinPerKm)}/km</span> ·{' '}
            <span className="font-mono-num">{formatCurrency(profile.greenMinPerHour)}/h</span> · custo{' '}
            <span className="font-mono-num">{formatCurrency(effectiveCostPerKm)}/km</span>{' '}
            ({isAutoCostActive ? 'auto' : 'manual'})
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 self-start sm:self-auto">
          {pipSupported && (
            <button
              type="button"
              onClick={() => void handleOpenPip()}
              className={`min-h-[42px] px-3.5 rounded-xl border text-xs font-semibold inline-flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap ${
                pipActive
                  ? 'border-emerald-500 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                  : 'border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-[#1C2532]'
              }`}
            >
              <PictureInPicture2 className="w-4 h-4" />
              {pipActive ? 'Fechar flutuante' : 'Janela flutuante'}
            </button>
          )}
          <button
            type="button"
            onClick={() => void onToggleVoice()}
            className={`min-h-[42px] px-3.5 rounded-xl border text-xs font-semibold inline-flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap ${
              profile.voiceEnabled
                ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                : 'border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-slate-600 dark:text-slate-400'
            }`}
          >
            {profile.voiceEnabled ? <Volume2 className="w-4 h-4" /> : <VolumeX className="w-4 h-4" />}
            {profile.voiceEnabled ? 'Voz ativa' : 'Voz muda'}
          </button>
        </div>
      </div>

      {/* Main 2-column layout */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left: Gigu-style Live Metric Bar + Verdict Card */}
        <div className="lg:col-span-6 space-y-4">
          {/* Exact Gigu-style compact floating metric bar */}
          {evaluation ? (
            <GiguBar
              evaluation={evaluation}
              platform={platform}
              extraMeta={extraMeta}
              pipSupported={pipSupported}
              pipActive={pipActive}
              onOpenPip={() => void handleOpenPip()}
            />
          ) : null}

          <div className={`border rounded-2xl p-6 transition-colors duration-200 ${semaphoreSurface}`}>
            {/* Traffic Light Indicator + Audio Replay */}
            <div className="flex items-center justify-between gap-4 mb-4">
              <div className="flex items-center gap-2.5" aria-hidden="true">
                <span
                  className={`w-3 h-3 rounded-full transition-opacity ${
                    evaluation?.rating === 'red' ? 'bg-red-500 opacity-100' : 'bg-red-500/20 opacity-40'
                  }`}
                />
                <span
                  className={`w-3 h-3 rounded-full transition-opacity ${
                    evaluation?.rating === 'yellow' ? 'bg-amber-400 opacity-100' : 'bg-amber-400/20 opacity-40'
                  }`}
                />
                <span
                  className={`w-3 h-3 rounded-full transition-opacity ${
                    evaluation?.rating === 'green' ? 'bg-emerald-500 opacity-100' : 'bg-emerald-500/20 opacity-40'
                  }`}
                />
              </div>

              {evaluation && (
                <button
                  type="button"
                  onClick={() =>
                    announceOffer(evaluation, {
                      voiceEnabled: true,
                      chimeEnabled: profile.chimeEnabled,
                      voiceRate: profile.voiceRate,
                    })
                  }
                  className="min-h-[36px] px-3 rounded-lg bg-black/5 dark:bg-white/10 hover:bg-black/10 dark:hover:bg-white/15 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer transition-colors"
                >
                  <Volume2 className="w-3.5 h-3.5" />
                  Ouvir resultado
                </button>
              )}
            </div>

            {!evaluation ? (
              <div className="py-4">
                <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white mb-2">
                  Pronto para avaliar uma oferta
                </h2>
                <p className="text-sm text-slate-600 dark:text-slate-400 leading-relaxed mb-5">
                  Ative o monitor de tela, envie um print da oferta ou teste um dos exemplos abaixo para ver a barra estilo Gigu em ação.
                </p>
                <div className="flex flex-wrap gap-2">
                  {PRESET_OFFERS.map((p) => (
                    <button
                      key={p.label}
                      type="button"
                      onClick={() => applyPreset(p)}
                      className="min-h-[40px] px-3.5 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#1C2532] hover:border-emerald-500/50 text-xs font-semibold text-slate-800 dark:text-slate-200 transition-colors cursor-pointer"
                    >
                      {p.label}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              <div>
                <div className={`text-xs font-semibold tracking-wide mb-0.5 ${semaphoreText}`}>
                  Semáforo:{' '}
                  {evaluation.rating === 'green'
                    ? 'VERDE'
                    : evaluation.rating === 'yellow'
                      ? 'AMARELO'
                      : 'VERMELHO'}
                </div>
                <h2 className={`font-display text-2xl sm:text-3xl font-extrabold tracking-tight ${semaphoreText}`}>
                  {evaluation.verdictLabel}
                </h2>
                <p className="text-sm text-slate-700 dark:text-slate-300 mt-1 leading-relaxed">
                  {evaluation.verdictDetail}
                </p>

                {/* Goal Checks */}
                <div className="mt-4 pt-4 border-t border-black/10 dark:border-white/10 grid grid-cols-2 gap-x-4 gap-y-2 text-xs">
                  <div className="flex items-center gap-1.5 text-slate-700 dark:text-slate-300">
                    {evaluation.checks.kmPass ? (
                      <Check className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400 shrink-0" />
                    ) : evaluation.checks.kmWarn ? (
                      <AlertTriangle className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400 shrink-0" />
                    ) : (
                      <X className="w-3.5 h-3.5 text-red-600 dark:text-red-400 shrink-0" />
                    )}
                    <span className="font-mono-num">
                      R$/km ≥ {formatCurrency(profile.greenMinPerKm)}
                    </span>
                  </div>
                  <div className="flex items-center gap-1.5 text-slate-700 dark:text-slate-300">
                    {evaluation.checks.hourPass ? (
                      <Check className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400 shrink-0" />
                    ) : evaluation.checks.hourWarn ? (
                      <AlertTriangle className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400 shrink-0" />
                    ) : (
                      <X className="w-3.5 h-3.5 text-red-600 dark:text-red-400 shrink-0" />
                    )}
                    <span className="font-mono-num">
                      R$/h ≥ {formatCurrency(profile.greenMinPerHour)}
                    </span>
                  </div>
                  <div className="text-slate-600 dark:text-slate-400">
                    Valor: <span className="font-mono-num font-semibold">{formatCurrency(evaluation.totalRevenue)}</span>
                  </div>
                  <div className="text-slate-600 dark:text-slate-400">
                    Custo est.: <span className="font-mono-num">{formatCurrency(evaluation.estimatedCost)}</span>
                  </div>
                </div>

                {/* Preset quick switch */}
                <div className="mt-4 flex flex-wrap gap-1.5">
                  {PRESET_OFFERS.map((p) => (
                    <button
                      key={p.label}
                      type="button"
                      onClick={() => applyPreset(p)}
                      className="min-h-[32px] px-2.5 rounded-lg bg-black/5 dark:bg-white/10 hover:bg-black/10 dark:hover:bg-white/15 text-[11px] font-medium text-slate-800 dark:text-slate-200 cursor-pointer transition-colors"
                    >
                      {p.label}
                    </button>
                  ))}
                </div>

                {/* Actions */}
                <div className="mt-5 flex flex-wrap gap-2.5">
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => void handleSave('completed')}
                    className="flex-1 min-w-[140px] min-h-[44px] px-4 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-60"
                  >
                    <Save className="w-4 h-4" />
                    Salvar corrida
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => void handleSave('rejected')}
                    className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-white/20 bg-white/70 dark:bg-black/25 hover:bg-white dark:hover:bg-black/40 text-slate-800 dark:text-slate-200 text-xs font-semibold transition-colors cursor-pointer disabled:opacity-60"
                  >
                    Registrar recusa
                  </button>
                  {(origin.trim() || destination.trim()) && (
                    <a
                      href={mapUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="min-h-[44px] px-4 rounded-xl bg-slate-900 dark:bg-white text-white dark:text-slate-900 text-xs font-semibold inline-flex items-center justify-center gap-1.5 hover:opacity-90 transition-opacity"
                    >
                      <Navigation className="w-3.5 h-3.5" />
                      Abrir mapa
                    </a>
                  )}
                </div>
              </div>
            )}
          </div>

          {feedback && (
            <div className="px-4 py-3 rounded-xl border border-emerald-500/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 text-sm">
              {feedback}
            </div>
          )}

          {/* Direct Map Shortcuts */}
          <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
            <h3 className="font-display text-sm font-bold text-slate-900 dark:text-white mb-3">
              Atalhos diretos para {profile.preferredMapApp === 'waze' ? 'Waze' : 'Google Maps'}
            </h3>
            <div className="grid grid-cols-2 gap-2.5">
              {QUICK_MAP_SHORTCUTS.map((sc) => (
                <a
                  key={sc.id}
                  href={buildMapSearchUrl(sc.query, profile.preferredMapApp)}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="min-h-[44px] px-3.5 rounded-xl border border-slate-200 dark:border-[#232E3E] hover:border-emerald-500/40 text-xs font-medium text-slate-800 dark:text-slate-200 flex items-center justify-between gap-2 transition-colors"
                >
                  <span className="truncate">{sc.label}</span>
                  <ExternalLink className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                </a>
              ))}
            </div>
          </div>
        </div>

        {/* Right: Live Screen Monitor + Screenshot Upload + Manual Inputs */}
        <div className="lg:col-span-6 space-y-4">
          {/* Real-time Screen Capture Monitor */}
          <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 space-y-3.5">
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-start gap-3">
                <div className="w-10 h-10 rounded-xl bg-sky-500/10 text-sky-600 dark:text-sky-400 flex items-center justify-center shrink-0">
                  <MonitorUp className="w-5 h-5" />
                </div>
                <div>
                  <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
                    Monitoramento de tela em tempo real
                  </h2>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                    Compartilhe a janela com o app Uber/99 (ex: espelhamento de celular no Chrome) para atualizar a barra automaticamente com alerta de voz.
                  </p>
                </div>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {!screenActive ? (
                <button
                  type="button"
                  onClick={() => void startScreenMonitor()}
                  className="min-h-[40px] px-4 rounded-xl bg-sky-600 hover:bg-sky-500 text-white text-xs font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors"
                >
                  <MonitorUp className="w-4 h-4" />
                  Iniciar monitor de tela
                </button>
              ) : (
                <>
                  <button
                    type="button"
                    disabled={analyzing}
                    onClick={() => void captureScreenFrame(false)}
                    className="min-h-[40px] px-4 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors disabled:opacity-60"
                  >
                    {analyzing ? <Loader2 className="w-4 h-4 animate-spin" /> : <ScanLine className="w-4 h-4" />}
                    Ler tela agora
                  </button>
                  <button
                    type="button"
                    onClick={() => setAutoScan((v) => !v)}
                    className={`min-h-[40px] px-3.5 rounded-xl border text-xs font-semibold cursor-pointer transition-colors ${
                      autoScan
                        ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                        : 'border-slate-200 dark:border-[#232E3E] text-slate-600 dark:text-slate-400'
                    }`}
                  >
                    {autoScan ? 'Auto a cada 6s: ligado' : 'Auto: pausado'}
                  </button>
                  <button
                    type="button"
                    onClick={stopScreenMonitor}
                    className="min-h-[40px] px-3.5 rounded-xl border border-red-500/40 bg-red-500/10 text-red-700 dark:text-red-300 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer"
                  >
                    <Square className="w-3.5 h-3.5" />
                    Parar
                  </button>
                </>
              )}
              {lastScanTime && (
                <span className="text-[11px] font-mono-num text-slate-500 dark:text-slate-400">
                  Última leitura: {lastScanTime}
                </span>
              )}
            </div>

            <div className="border-t border-slate-100 dark:border-[#1F2937] pt-3 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <p className="text-[11px] text-slate-500 dark:text-slate-400 leading-relaxed">
                Para leitura automática em segundo plano e barra flutuante por cima da Uber/99/inDrive no celular, baixe o projeto Android nativo (Kotlin) pronto para gerar o APK no GitHub Actions ou Android Studio.
              </p>
              <a
                href="/downloads/RotaLucro-Android.zip"
                download="RotaLucro-Android.zip"
                className="min-h-[38px] px-3.5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors whitespace-nowrap shrink-0"
              >
                <Download className="w-3.5 h-3.5" />
                Baixar projeto APK
              </a>
            </div>
          </div>

          {/* Screenshot Scanner */}
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragging(false);
              const file = e.dataTransfer.files?.[0];
              if (file) void handleAnalyzeFile(file);
            }}
            className={`border-2 border-dashed rounded-2xl p-5 transition-colors ${
              dragging
                ? 'border-emerald-500 bg-emerald-500/10'
                : 'border-slate-300 dark:border-[#2D3B4E] bg-white dark:bg-[#131A23]'
            }`}
          >
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={(e) => {
                const f = e.target.files?.[0];
                if (f) void handleAnalyzeFile(f);
                e.target.value = '';
              }}
            />

            <div className="flex flex-col sm:flex-row sm:items-center gap-4">
              {screenshotPreview ? (
                <div className="relative w-24 h-24 rounded-xl overflow-hidden border border-slate-200 dark:border-[#232E3E] shrink-0 bg-slate-900">
                  <img
                    src={screenshotPreview}
                    alt="Captura de tela da oferta"
                    className="w-full h-full object-cover"
                  />
                  <button
                    type="button"
                    onClick={() => setScreenshotPreview(null)}
                    className="absolute top-1 right-1 w-6 h-6 rounded-full bg-black/70 text-white flex items-center justify-center cursor-pointer"
                    aria-label="Remover imagem"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              ) : (
                <div className="w-12 h-12 rounded-xl bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 flex items-center justify-center shrink-0">
                  {analyzing ? <Loader2 className="w-6 h-6 animate-spin" /> : <Camera className="w-6 h-6" />}
                </div>
              )}

              <div className="flex-1 min-w-0">
                <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
                  Leitura rápida de captura (print)
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                  Envie, arraste ou cole (Ctrl+V) o print da oferta do Uber, 99 ou inDrive. Extrai valor, busca, viagem, nota, dinâmica e pagamento.
                </p>
                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={analyzing}
                    onClick={() => fileInputRef.current?.click()}
                    className="min-h-[40px] px-4 rounded-xl bg-slate-900 dark:bg-white text-white dark:text-slate-900 text-xs font-semibold inline-flex items-center gap-2 hover:opacity-90 transition-opacity cursor-pointer disabled:opacity-60"
                  >
                    {analyzing ? (
                      <>
                        <Loader2 className="w-3.5 h-3.5 animate-spin" />
                        Lendo print...
                      </>
                    ) : (
                      <>
                        <ImagePlus className="w-3.5 h-3.5" />
                        Enviar captura
                      </>
                    )}
                  </button>
                </div>
              </div>
            </div>

            {analyzeError && (
              <p className="mt-3 text-xs text-red-600 dark:text-red-400">{analyzeError}</p>
            )}
          </div>

          {/* Manual Offer Calculator */}
          <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
                Dados da oferta
              </h2>
              <button
                type="button"
                onClick={handleClear}
                className="text-xs font-medium text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                Limpar
              </button>
            </div>

            {/* Platform selector */}
            <div className="flex flex-wrap gap-1.5">
              {(['uber', '99', 'indrive', 'particular'] as RidePlatform[]).map((pl) => (
                <button
                  key={pl}
                  type="button"
                  onClick={() => setPlatform(pl)}
                  className={`min-h-[38px] px-3.5 rounded-lg text-xs font-semibold border transition-colors cursor-pointer ${
                    platform === pl
                      ? 'border-emerald-500 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                      : 'border-slate-200 dark:border-[#232E3E] text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  {PLATFORM_LABELS[pl]}
                </button>
              ))}
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Valor (R$)</span>
                <input
                  type="text"
                  inputMode="decimal"
                  value={fare}
                  onChange={(e) => setFare(e.target.value)}
                  placeholder="23,40"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Viagem (km)</span>
                <input
                  type="text"
                  inputMode="decimal"
                  value={tripKm}
                  onChange={(e) => setTripKm(e.target.value)}
                  placeholder="12"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Tempo (min)</span>
                <input
                  type="text"
                  inputMode="numeric"
                  value={tripMin}
                  onChange={(e) => setTripMin(e.target.value)}
                  placeholder="25"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Até embarque (km)</span>
                <input
                  type="text"
                  inputMode="decimal"
                  value={pickupKm}
                  onChange={(e) => setPickupKm(e.target.value)}
                  placeholder="2,2"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Busca (min)</span>
                <input
                  type="text"
                  inputMode="numeric"
                  value={pickupMin}
                  onChange={(e) => setPickupMin(e.target.value)}
                  placeholder="7"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Nota passag.</span>
                <input
                  type="text"
                  inputMode="decimal"
                  value={passengerRating}
                  onChange={(e) => setPassengerRating(e.target.value)}
                  placeholder="5,00"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Origem / bairro</span>
                <input
                  type="text"
                  maxLength={120}
                  value={origin}
                  onChange={(e) => setOrigin(e.target.value)}
                  placeholder="Ex: Monte Castelo"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>

              <label className="block">
                <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Destino / bairro</span>
                <input
                  type="text"
                  maxLength={120}
                  value={destination}
                  onChange={(e) => setDestination(e.target.value)}
                  placeholder="Ex: Aero Rancho"
                  className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </label>
            </div>

            <label className="block">
              <span className="text-xs font-medium text-slate-600 dark:text-slate-400">Observação (opcional)</span>
              <input
                type="text"
                maxLength={300}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Ex: dinâmica 1.1x, parada extra"
                className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
              />
            </label>
          </div>
        </div>
      </div>
    </div>
  );
}
