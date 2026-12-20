import type {
  DriverProfile,
  ExpenseCategory,
  ExpenseRecord,
  OfferEvaluation,
  PeriodFilter,
  RidePlatform,
  RideRecord,
  SemaphoreRating,
  ShiftRecord,
} from '../types/models';

export const PLATFORM_LABELS: Record<RidePlatform, string> = {
  uber: 'Uber',
  '99': '99',
  indrive: 'inDrive',
  particular: 'Particular',
  outro: 'Outro',
};

export const EXPENSE_CATEGORY_LABELS: Record<ExpenseCategory, string> = {
  combustivel: 'Combustível',
  manutencao: 'Manutenção',
  aluguel: 'Aluguel / Parcela',
  seguro: 'Seguro',
  lavagem: 'Lavagem',
  pedagio: 'Pedágio / Estac.',
  alimentacao: 'Alimentação',
  internet: 'Internet / Celular',
  outros: 'Outros',
};

export const RATING_LABELS: Record<SemaphoreRating, string> = {
  green: 'Excelente',
  yellow: 'Avaliar',
  red: 'Baixo retorno',
};

export function todayISODate(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function formatCurrency(value: number): string {
  if (!Number.isFinite(value)) return 'R$ 0,00';
  return value.toLocaleString('pt-BR', {
    style: 'currency',
    currency: 'BRL',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
}

export function formatNumber(value: number, decimals = 1): string {
  if (!Number.isFinite(value)) return '0';
  return value.toLocaleString('pt-BR', {
    minimumFractionDigits: decimals,
    maximumFractionDigits: decimals,
  });
}

export function formatDateBR(isoDate: string): string {
  if (!isoDate || isoDate.length !== 10) return isoDate;
  const [y, m, d] = isoDate.split('-');
  return `${d}/${m}/${y}`;
}

export function formatShortDateBR(isoDate: string): string {
  if (!isoDate || isoDate.length !== 10) return isoDate;
  const [, m, d] = isoDate.split('-');
  return `${d}/${m}`;
}

export function formatDuration(minutes: number): string {
  const rounded = Math.max(0, Math.round(minutes));
  const h = Math.floor(rounded / 60);
  const m = rounded % 60;
  if (h === 0) return `${m} min`;
  if (m === 0) return `${h}h`;
  return `${h}h ${m}min`;
}

export function formatCompactDuration(minutes: number): string {
  const rounded = Math.max(0, Math.round(minutes));
  const h = Math.floor(rounded / 60);
  const m = String(rounded % 60).padStart(2, '0');
  return `${h}h${m}m`;
}

export function isDateInPeriod(isoDate: string, period: PeriodFilter): boolean {
  if (period === 'all') return true;
  const today = todayISODate();
  if (period === 'today') return isoDate === today;

  const target = new Date(`${isoDate}T12:00:00`);
  const now = new Date(`${today}T12:00:00`);
  const diffDays = (now.getTime() - target.getTime()) / (1000 * 60 * 60 * 24);
  if (period === '7d') return diffDays >= -1 && diffDays < 7;
  if (period === '30d') return diffDays >= -1 && diffDays < 30;
  return true;
}

export function computeEffectiveCostPerKm(
  profile: DriverProfile,
  expenses: ExpenseRecord[],
  shifts: ShiftRecord[],
  rides: RideRecord[],
): { value: number; isAutoActive: boolean; totalKmUsed: number } {
  if (profile.costPerKmMode === 'manual') {
    return { value: profile.manualCostPerKm, isAutoActive: false, totalKmUsed: 0 };
  }

  const totalExpenses = expenses.reduce((sum, e) => sum + e.amount, 0);
  const shiftKm = shifts.reduce((sum, s) => sum + s.totalKm, 0);
  const rideKm = rides
    .filter((r) => r.status !== 'rejected')
    .reduce((sum, r) => sum + r.tripDistanceKm + r.pickupDistanceKm, 0);
  const totalKm = Math.max(shiftKm, rideKm);

  if (totalExpenses <= 0 || totalKm < 10) {
    return { value: profile.manualCostPerKm, isAutoActive: false, totalKmUsed: totalKm };
  }

  return {
    value: Math.min(20, Math.round((totalExpenses / totalKm) * 100) / 100),
    isAutoActive: true,
    totalKmUsed: totalKm,
  };
}

export function evaluateRideOffer(
  input: {
    fare: number;
    tip?: number;
    tripDistanceKm: number;
    pickupDistanceKm: number;
    tripDurationMin: number;
    pickupDurationMin: number;
    passengerRating?: number;
  },
  profile: Pick<
    DriverProfile,
    'greenMinPerKm' | 'greenMinPerHour' | 'yellowMinPerKm' | 'yellowMinPerHour' | 'minFare' | 'minRating'
  >,
  costPerKm: number,
): OfferEvaluation {
  const totalDistanceKm = Math.max(0, input.tripDistanceKm + input.pickupDistanceKm);
  const totalDurationMin = Math.max(0, input.tripDurationMin + input.pickupDurationMin);
  const totalRevenue = Math.max(0, input.fare + (input.tip ?? 0));
  const estimatedCost = totalDistanceKm * Math.max(0, costPerKm);
  const netProfit = totalRevenue - estimatedCost;

  const pricePerKm = totalDistanceKm > 0 ? totalRevenue / totalDistanceKm : 0;
  const pricePerHour = totalDurationMin > 0 ? (totalRevenue / totalDurationMin) * 60 : 0;
  const pricePerMin = totalDurationMin > 0 ? totalRevenue / totalDurationMin : 0;
  const netPerKm = totalDistanceKm > 0 ? netProfit / totalDistanceKm : 0;
  const netPerHour = totalDurationMin > 0 ? (netProfit / totalDurationMin) * 60 : 0;

  const kmPass = pricePerKm >= profile.greenMinPerKm;
  const kmWarn = pricePerKm >= profile.yellowMinPerKm;
  const hourPass = pricePerHour >= profile.greenMinPerHour;
  const hourWarn = pricePerHour >= profile.yellowMinPerHour;
  const farePass = totalRevenue >= profile.minFare;
  const ratingValue = input.passengerRating ?? 0;
  const ratingPass = ratingValue === 0 || profile.minRating === 0 || ratingValue >= profile.minRating;

  const kmRating: SemaphoreRating = kmPass ? 'green' : kmWarn ? 'yellow' : 'red';
  const hourRating: SemaphoreRating = hourPass ? 'green' : hourWarn ? 'yellow' : 'red';
  const minRatingColor: SemaphoreRating =
    pricePerMin >= profile.greenMinPerHour / 60
      ? 'green'
      : pricePerMin >= profile.yellowMinPerHour / 60
        ? 'yellow'
        : 'red';
  const passRatingColor: SemaphoreRating | 'neutral' =
    ratingValue <= 0
      ? 'neutral'
      : ratingValue >= Math.max(4.8, profile.minRating)
        ? 'green'
        : ratingValue >= profile.minRating
          ? 'yellow'
          : 'red';

  let rating: SemaphoreRating = 'red';
  let verdictLabel = 'Recusar oferta';
  let verdictDetail = 'Abaixo das metas mínimas de ganho por km ou por hora.';

  if (netProfit <= 0 && totalRevenue > 0) {
    rating = 'red';
    verdictLabel = 'Prejuízo estimado';
    verdictDetail = `O custo estimado (${formatCurrency(estimatedCost)}) supera ou iguala o valor da corrida.`;
  } else if (kmPass && hourPass && farePass && ratingPass) {
    rating = 'green';
    verdictLabel = 'Aceitar corrida';
    verdictDetail = 'Atinge todas as suas metas de ganho por km, hora, valor e nota.';
  } else if (kmWarn && hourWarn && farePass) {
    rating = 'yellow';
    verdictLabel = 'Avaliar contexto';
    verdictDetail = ratingPass
      ? 'Retorno intermediário: pode valer se levar a uma região com demanda.'
      : 'Ganhos razoáveis, mas a nota do passageiro está abaixo da sua meta.';
  } else {
    rating = 'red';
    verdictLabel = 'Recusar oferta';
    if (!farePass) {
      verdictDetail = `Valor abaixo do mínimo definido (${formatCurrency(profile.minFare)}).`;
    } else if (!kmWarn && !hourWarn) {
      verdictDetail = 'Tanto R$/km quanto R$/hora estão abaixo do piso amarelo.';
    } else if (!kmWarn) {
      verdictDetail = `R$/km (${formatCurrency(pricePerKm)}) está abaixo do mínimo (${formatCurrency(profile.yellowMinPerKm)}).`;
    } else {
      verdictDetail = `R$/hora (${formatCurrency(pricePerHour)}) está abaixo do mínimo (${formatCurrency(profile.yellowMinPerHour)}).`;
    }
  }

  return {
    totalDistanceKm,
    totalDurationMin,
    totalRevenue,
    estimatedCost,
    netProfit,
    pricePerKm,
    pricePerHour,
    pricePerMin,
    netPerKm,
    netPerHour,
    passengerRatingValue: ratingValue,
    rating,
    metricRatings: {
      km: kmRating,
      hour: hourRating,
      rating: passRatingColor,
      min: minRatingColor,
    },
    verdictLabel,
    verdictDetail,
    checks: {
      kmPass,
      kmWarn,
      hourPass,
      hourWarn,
      farePass,
      ratingPass,
    },
  };
}

export interface DailyChartPoint {
  date: string;
  label: string;
  ganhos: number;
  despesas: number;
  lucro: number;
}

export function buildDailyChartData(
  rides: RideRecord[],
  expenses: ExpenseRecord[],
  maxDays = 14,
): DailyChartPoint[] {
  const map = new Map<string, { ganhos: number; despesas: number }>();

  for (const ride of rides) {
    if (ride.status === 'rejected') continue;
    const prev = map.get(ride.date) ?? { ganhos: 0, despesas: 0 };
    prev.ganhos += ride.fare + ride.tip;
    map.set(ride.date, prev);
  }

  for (const exp of expenses) {
    const prev = map.get(exp.date) ?? { ganhos: 0, despesas: 0 };
    prev.despesas += exp.amount;
    map.set(exp.date, prev);
  }

  return Array.from(map.entries())
    .sort((a, b) => a[0].localeCompare(b[0]))
    .slice(-maxDays)
    .map(([date, vals]) => ({
      date,
      label: formatShortDateBR(date),
      ganhos: Math.round(vals.ganhos * 100) / 100,
      despesas: Math.round(vals.despesas * 100) / 100,
      lucro: Math.round((vals.ganhos - vals.despesas) * 100) / 100,
    }));
}
