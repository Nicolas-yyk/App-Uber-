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

export function announceOffer(
  evaluation: OfferEvaluation,
  opts: { chimeEnabled: boolean },
): void {
  if (opts.chimeEnabled) {
    playSemaphoreChime(evaluation.rating);
  }
}
