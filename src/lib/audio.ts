import type { OfferEvaluation, SemaphoreRating } from '../types/models';

let audioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
  if (!Ctx) return null;
  if (!audioCtx) {
    audioCtx = new Ctx();
  }
  if (audioCtx.state === 'suspended') {
    audioCtx.resume().catch(() => {});
  }
  return audioCtx;
}

export function playSemaphoreChime(rating: SemaphoreRating): void {
  const ctx = getAudioContext();
  if (!ctx) return;

  const now = ctx.currentTime;
  const notes =
    rating === 'green'
      ? [
          { freq: 587.33, start: 0, dur: 0.11 },
          { freq: 880, start: 0.12, dur: 0.18 },
        ]
      : rating === 'yellow'
        ? [
            { freq: 440, start: 0, dur: 0.14 },
            { freq: 440, start: 0.18, dur: 0.14 },
          ]
        : [
            { freq: 293.66, start: 0, dur: 0.16 },
            { freq: 220, start: 0.18, dur: 0.24 },
          ];

  for (const n of notes) {
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = rating === 'red' ? 'triangle' : 'sine';
    osc.frequency.setValueAtTime(n.freq, now + n.start);
    gain.gain.setValueAtTime(0.001, now + n.start);
    gain.gain.exponentialRampToValueAtTime(0.14, now + n.start + 0.02);
    gain.gain.exponentialRampToValueAtTime(0.001, now + n.start + n.dur);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now + n.start);
    osc.stop(now + n.start + n.dur + 0.02);
  }
}

export function speakText(text: string, rate = 1.05): void {
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) return;
  try {
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = 'pt-BR';
    utterance.rate = Math.max(0.6, Math.min(1.6, rate));
    utterance.pitch = 1;
    const voices = window.speechSynthesis.getVoices();
    const ptVoice = voices.find((v) => v.lang.toLowerCase().startsWith('pt-br')) || voices.find((v) => v.lang.toLowerCase().startsWith('pt'));
    if (ptVoice) utterance.voice = ptVoice;
    window.speechSynthesis.speak(utterance);
  } catch {
    // Ignore browser speech synthesis failures
  }
}

function spokenBRL(val: number): string {
  const abs = Math.abs(val);
  const reais = Math.floor(abs);
  const centavos = Math.round((abs - reais) * 100);
  const sign = val < 0 ? 'prejuízo de ' : '';
  if (centavos === 0) return `${sign}${reais} reais`;
  return `${sign}${reais} e ${String(centavos).padStart(2, '0')}`;
}

export function announceOffer(
  evaluation: OfferEvaluation,
  opts: { voiceEnabled: boolean; chimeEnabled: boolean; voiceRate: number },
): void {
  if (opts.chimeEnabled) {
    playSemaphoreChime(evaluation.rating);
  }
  if (!opts.voiceEnabled) return;

  const statusText =
    evaluation.rating === 'green'
      ? 'Corrida verde! Aceitar.'
      : evaluation.rating === 'yellow'
        ? 'Corrida amarela! Avalie.'
        : 'Corrida vermelha! Recusar.';

  const message =
    `${statusText} ${spokenBRL(evaluation.pricePerKm)} por quilômetro, ` +
    `${Math.round(evaluation.pricePerHour)} reais por hora, ` +
    `lucro líquido de ${spokenBRL(evaluation.netProfit)}.`;

  window.setTimeout(() => speakText(message, opts.voiceRate), opts.chimeEnabled ? 300 : 0);
}
