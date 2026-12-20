import { PictureInPicture2 } from 'lucide-react';
import type { ExtraOfferMeta, OfferEvaluation, RidePlatform, SemaphoreRating } from '../types/models';
import { formatCompactDuration, formatCurrency, formatNumber, PLATFORM_LABELS } from '../lib/calculations';

interface GiguBarProps {
  evaluation: OfferEvaluation;
  platform: RidePlatform;
  extraMeta?: ExtraOfferMeta;
  onOpenPip?: () => void;
  pipSupported?: boolean;
  pipActive?: boolean;
}

const BAR_COLOR: Record<SemaphoreRating | 'neutral', string> = {
  green: 'bg-emerald-500',
  yellow: 'bg-amber-400',
  red: 'bg-red-500',
  neutral: 'bg-slate-500',
};

const LABEL_COLOR: Record<SemaphoreRating | 'neutral', string> = {
  green: 'text-emerald-400',
  yellow: 'text-amber-300',
  red: 'text-red-400',
  neutral: 'text-slate-400',
};

const STATUS_WORD: Record<SemaphoreRating | 'neutral', string> = {
  green: 'Bom',
  yellow: 'Médio',
  red: 'Baixo',
  neutral: 'Sem nota',
};

const PLATFORM_STYLE: Record<RidePlatform, string> = {
  '99': 'bg-amber-400 text-slate-950',
  uber: 'bg-white text-slate-950',
  indrive: 'bg-lime-400 text-slate-950',
  particular: 'bg-sky-400 text-slate-950',
  outro: 'bg-slate-300 text-slate-950',
};

function fmtDec(val: number): string {
  return formatNumber(val, 2);
}

export function GiguBar({
  evaluation,
  platform,
  extraMeta,
  onOpenPip,
  pipSupported = false,
  pipActive = false,
}: GiguBarProps) {
  const outerBorder =
    evaluation.rating === 'green'
      ? 'border-emerald-500/70'
      : evaluation.rating === 'yellow'
        ? 'border-amber-400/70'
        : 'border-red-500/70';

  const metrics: {
    id: string;
    label: string;
    value: string;
    color: SemaphoreRating | 'neutral';
  }[] = [
    {
      id: 'km',
      label: 'R$/Km',
      value: fmtDec(evaluation.pricePerKm),
      color: evaluation.metricRatings.km,
    },
    {
      id: 'hour',
      label: 'R$/Hora',
      value: fmtDec(evaluation.pricePerHour),
      color: evaluation.metricRatings.hour,
    },
    {
      id: 'rating',
      label: 'Nota',
      value: evaluation.passengerRatingValue > 0 ? fmtDec(evaluation.passengerRatingValue) : '—',
      color: evaluation.metricRatings.rating,
    },
    {
      id: 'min',
      label: 'R$/Min',
      value: fmtDec(evaluation.pricePerMin),
      color: evaluation.metricRatings.min,
    },
  ];

  return (
    <div
      className={`rounded-2xl bg-[#101815] text-white border-2 ${outerBorder} px-4 py-3.5 shadow-lg`}
      role="region"
      aria-label="Barra de métricas em tempo real"
    >
      {/* 4 Gigu-style metrics with vertical semaphore indicators */}
      <div className="grid grid-cols-4 gap-2 sm:gap-3">
        {metrics.map((m) => (
          <div key={m.id} className="min-w-0">
            <div className="text-[11px] font-medium text-slate-300/90 leading-none mb-1.5 flex items-center justify-between gap-1">
              <span className="truncate">{m.label}</span>
              <span className={`text-[9px] font-semibold sr-only ${LABEL_COLOR[m.color]}`}>
                {STATUS_WORD[m.color]}
              </span>
            </div>
            <div className="flex items-center gap-2 min-w-0">
              <span
                aria-hidden="true"
                className={`w-[4px] h-7 rounded-full shrink-0 ${BAR_COLOR[m.color]}`}
                title={`${m.label}: ${STATUS_WORD[m.color]}`}
              />
              <span className="font-mono-num text-[17px] sm:text-[21px] font-extrabold tracking-tight leading-none text-white truncate">
                {m.value}
              </span>
            </div>
          </div>
        ))}
      </div>

      {/* Bottom strip: platform mark + duration • total km + extra meta + PiP trigger */}
      <div className="mt-3 pt-2.5 border-t border-white/10 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex flex-wrap items-center gap-2 min-w-0">
          <span
            className={`inline-flex items-center justify-center h-5 px-1.5 rounded text-[11px] font-extrabold leading-none shrink-0 ${PLATFORM_STYLE[platform]}`}
          >
            {PLATFORM_LABELS[platform]}
          </span>
          <span className="font-mono-num font-bold text-white">
            {formatCompactDuration(evaluation.totalDurationMin)}
          </span>
          <span className="text-slate-400" aria-hidden="true">
            •
          </span>
          <span className="font-mono-num font-bold text-white">
            {formatNumber(evaluation.totalDistanceKm, 1)}km
          </span>
          {extraMeta?.surgeMultiplier && extraMeta.surgeMultiplier > 1 ? (
            <>
              <span className="text-slate-400" aria-hidden="true">
                ·
              </span>
              <span className="font-mono-num font-semibold text-amber-300">
                {formatNumber(extraMeta.surgeMultiplier, 1)}x
              </span>
            </>
          ) : null}
          {extraMeta?.paymentMethod ? (
            <>
              <span className="text-slate-400" aria-hidden="true">
                ·
              </span>
              <span className="text-slate-300">{extraMeta.paymentMethod}</span>
            </>
          ) : null}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <span className="font-mono-num text-[11px] font-semibold text-emerald-300">
            Líq. {formatCurrency(evaluation.netProfit)}
          </span>
          {pipSupported && onOpenPip && (
            <button
              type="button"
              onClick={onOpenPip}
              className={`min-h-[28px] px-2.5 rounded-lg text-[11px] font-semibold inline-flex items-center gap-1 transition-colors cursor-pointer ${
                pipActive
                  ? 'bg-emerald-500 text-slate-950'
                  : 'bg-white/10 hover:bg-white/20 text-white'
              }`}
              title="Abrir janela flutuante sempre visível"
            >
              <PictureInPicture2 className="w-3.5 h-3.5" />
              {pipActive ? 'Flutuando' : 'Flutuar'}
            </button>
          )}
        </div>
      </div>

      {/* Optional contextual line from offer card (bonus wait fee / rides count) */}
      {(extraMeta?.bonusNote || (extraMeta?.passengerRidesCount ?? 0) > 0) && (
        <div className="mt-1.5 text-[11px] text-slate-300/90 flex flex-wrap items-center gap-x-2">
          {extraMeta?.bonusNote && <span className="text-amber-300">{extraMeta.bonusNote}</span>}
          {extraMeta?.bonusNote && (extraMeta?.passengerRidesCount ?? 0) > 0 && (
            <span aria-hidden="true">·</span>
          )}
          {(extraMeta?.passengerRidesCount ?? 0) > 0 && (
            <span>{extraMeta?.passengerRidesCount} corridas</span>
          )}
        </div>
      )}
    </div>
  );
}
