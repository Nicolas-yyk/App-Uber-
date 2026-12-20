import { useMemo } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { ArrowUpRight, ExternalLink, Radar, Plus, Receipt, Route } from 'lucide-react';
import type {
  ActiveTab,
  DriverProfile,
  ExpenseCategory,
  ExpenseRecord,
  PeriodFilter,
  RideRecord,
  ShiftRecord,
} from '../types/models';
import {
  buildDailyChartData,
  EXPENSE_CATEGORY_LABELS,
  formatCurrency,
  formatDateBR,
  formatDuration,
  formatNumber,
  isDateInPeriod,
  PLATFORM_LABELS,
  RATING_LABELS,
  todayISODate,
} from '../lib/calculations';
import { buildMapSearchUrl, QUICK_MAP_SHORTCUTS } from '../lib/maps';

interface OverviewViewProps {
  profile: DriverProfile;
  rides: RideRecord[];
  expenses: ExpenseRecord[];
  shifts: ShiftRecord[];
  period: PeriodFilter;
  onChangePeriod: (p: PeriodFilter) => void;
  effectiveCostPerKm: number;
  isAutoCostActive: boolean;
  darkMode: boolean;
  onNavigate: (tab: ActiveTab) => void;
}

const PERIOD_OPTIONS: { id: PeriodFilter; label: string }[] = [
  { id: 'today', label: 'Hoje' },
  { id: '7d', label: '7 dias' },
  { id: '30d', label: '30 dias' },
  { id: 'all', label: 'Tudo' },
];

export function OverviewView({
  profile,
  rides,
  expenses,
  shifts,
  period,
  onChangePeriod,
  effectiveCostPerKm,
  isAutoCostActive,
  darkMode,
  onNavigate,
}: OverviewViewProps) {
  const stats = useMemo(() => {
    const fRides = rides.filter((r) => isDateInPeriod(r.date, period) && r.status !== 'rejected');
    const fExpenses = expenses.filter((e) => isDateInPeriod(e.date, period));
    const fShifts = shifts.filter((s) => isDateInPeriod(s.date, period));

    const grossRevenue = fRides.reduce((s, r) => s + r.fare + r.tip, 0);
    const totalExpenses = fExpenses.reduce((s, e) => s + e.amount, 0);
    const netProfit = grossRevenue - totalExpenses;
    const shiftKm = fShifts.reduce((s, sh) => s + sh.totalKm, 0);
    const rideKm = fRides.reduce((s, r) => s + r.tripDistanceKm + r.pickupDistanceKm, 0);
    const totalKm = Math.max(shiftKm, rideKm);

    const shiftMinutes = fShifts.reduce((s, sh) => s + sh.durationMinutes, 0);
    const rideMinutes = fRides.reduce((s, r) => s + r.tripDurationMin + r.pickupDurationMin, 0);
    const totalMinutes = Math.max(shiftMinutes, rideMinutes);

    const revenuePerKm = totalKm > 0 ? grossRevenue / totalKm : 0;
    const netPerKm = totalKm > 0 ? netProfit / totalKm : 0;
    const costPerKm = totalKm > 0 ? totalExpenses / totalKm : 0;
    const revenuePerHour = totalMinutes > 0 ? (grossRevenue / totalMinutes) * 60 : 0;
    const marginPct = grossRevenue > 0 ? (netProfit / grossRevenue) * 100 : 0;

    const today = todayISODate();
    const todayRevenue = rides
      .filter((r) => r.date === today && r.status !== 'rejected')
      .reduce((s, r) => s + r.fare + r.tip, 0);
    const todayExpense = expenses
      .filter((e) => e.date === today)
      .reduce((s, e) => s + e.amount, 0);
    const todayNet = todayRevenue - todayExpense;

    const currentMonth = today.slice(0, 7);
    const monthNet =
      rides
        .filter((r) => r.date.startsWith(currentMonth) && r.status !== 'rejected')
        .reduce((s, r) => s + r.fare + r.tip, 0) -
      expenses
        .filter((e) => e.date.startsWith(currentMonth))
        .reduce((s, e) => s + e.amount, 0);

    const expByCategory = new Map<ExpenseCategory, number>();
    for (const e of fExpenses) {
      expByCategory.set(e.category, (expByCategory.get(e.category) ?? 0) + e.amount);
    }
    const categoryBreakdown = Array.from(expByCategory.entries())
      .map(([cat, amount]) => ({
        category: cat,
        label: EXPENSE_CATEGORY_LABELS[cat],
        amount,
        pct: totalExpenses > 0 ? (amount / totalExpenses) * 100 : 0,
      }))
      .sort((a, b) => b.amount - a.amount)
      .slice(0, 5);

    const ratingCounts = {
      green: fRides.filter((r) => r.rating === 'green').length,
      yellow: fRides.filter((r) => r.rating === 'yellow').length,
      red: fRides.filter((r) => r.rating === 'red').length,
    };

    const chartData = buildDailyChartData(
      rides.filter((r) => isDateInPeriod(r.date, period)),
      fExpenses,
      14,
    );

    const recentRides = rides.slice(0, 5);

    return {
      grossRevenue,
      totalExpenses,
      netProfit,
      totalKm,
      rideKm,
      shiftKm,
      totalMinutes,
      rideCount: fRides.length,
      revenuePerKm,
      netPerKm,
      costPerKm,
      revenuePerHour,
      marginPct,
      todayNet,
      todayRevenue,
      monthNet,
      categoryBreakdown,
      ratingCounts,
      chartData,
      recentRides,
    };
  }, [rides, expenses, shifts, period]);

  const dailyPct = profile.dailyGoal > 0 ? Math.max(0, Math.min(100, (stats.todayNet / profile.dailyGoal) * 100)) : 0;
  const monthlyPct = profile.monthlyGoal > 0 ? Math.max(0, Math.min(100, (stats.monthNet / profile.monthlyGoal) * 100)) : 0;

  const hasAnyData = rides.length > 0 || expenses.length > 0 || shifts.length > 0;
  const axisColor = darkMode ? '#94A3B8' : '#64748B';
  const gridColor = darkMode ? '#232E3E' : '#E2E8F0';
  const tooltipBg = darkMode ? '#131A23' : '#FFFFFF';
  const tooltipBorder = darkMode ? '#232E3E' : '#E2E8F0';

  return (
    <div className="space-y-6">
      {/* Toolbar */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Resumo financeiro
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            {profile.vehicleLabel ? `${profile.vehicleLabel} · ` : ''}Custo no copiloto:{' '}
            <span className="font-mono-num font-medium text-slate-800 dark:text-slate-200">
              {formatCurrency(effectiveCostPerKm)}/km
            </span>{' '}
            ({isAutoCostActive ? 'automático pelos gastos' : 'valor manual'})
          </p>
        </div>

        <div
          className="inline-flex items-center p-1 rounded-xl bg-slate-200/70 dark:bg-[#131A23] border border-slate-200 dark:border-[#232E3E] self-start sm:self-auto"
          role="tablist"
          aria-label="Filtrar período"
        >
          {PERIOD_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              role="tab"
              aria-selected={period === opt.id}
              onClick={() => onChangePeriod(opt.id)}
              className={`min-h-[36px] px-3.5 rounded-lg text-xs font-semibold transition-colors cursor-pointer whitespace-nowrap shrink-0 ${
                period === opt.id
                  ? 'bg-white dark:bg-[#232E3E] text-slate-900 dark:text-white shadow-sm'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {/* Empty onboarding prompt */}
      {!hasAnyData && (
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-6 sm:p-8 flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div className="max-w-xl">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Comece registrando sua primeira corrida ou turno
            </h2>
            <p className="text-sm text-slate-600 dark:text-slate-400 mt-1 leading-relaxed">
              Use o Copiloto para avaliar uma oferta com o semáforo de valores (ou enviando um print da corrida) e acompanhe seu lucro líquido real aqui.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={() => onNavigate('copilot')}
              className="min-h-[44px] px-5 py-2.5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Radar className="w-4 h-4" />
              Abrir copiloto
            </button>
            <button
              type="button"
              onClick={() => onNavigate('expenses')}
              className="min-h-[44px] px-4 py-2.5 rounded-xl border border-slate-200 dark:border-[#232E3E] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-slate-800 dark:text-slate-200 text-sm font-semibold inline-flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Receipt className="w-4 h-4" />
              Lançar despesa
            </button>
          </div>
        </div>
      )}

      {/* Primary KPI Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs font-medium text-slate-500 dark:text-slate-400">Lucro líquido</p>
          <p
            className={`font-mono-num text-2xl sm:text-3xl font-bold mt-2 tracking-tight ${
              stats.netProfit < 0
                ? 'text-red-600 dark:text-red-400'
                : 'text-emerald-600 dark:text-emerald-400'
            }`}
          >
            {formatCurrency(stats.netProfit)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-2">
            Margem <span className="font-mono-num">{formatNumber(stats.marginPct, 0)}%</span> ·{' '}
            <span className="font-mono-num">{formatCurrency(stats.netPerKm)}/km</span>
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs font-medium text-slate-500 dark:text-slate-400">Faturamento bruto</p>
          <p className="font-mono-num text-2xl sm:text-3xl font-bold mt-2 tracking-tight text-slate-900 dark:text-white">
            {formatCurrency(stats.grossRevenue)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-2">
            <span className="font-mono-num">{stats.rideCount}</span> corridas ·{' '}
            <span className="font-mono-num">{formatCurrency(stats.revenuePerHour)}/h</span>
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs font-medium text-slate-500 dark:text-slate-400">Despesas totais</p>
          <p className="font-mono-num text-2xl sm:text-3xl font-bold mt-2 tracking-tight text-slate-900 dark:text-white">
            {formatCurrency(stats.totalExpenses)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-2">
            Custo real <span className="font-mono-num">{formatCurrency(stats.costPerKm)}/km</span>
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs font-medium text-slate-500 dark:text-slate-400">Quilometragem</p>
          <p className="font-mono-num text-2xl sm:text-3xl font-bold mt-2 tracking-tight text-slate-900 dark:text-white">
            {formatNumber(stats.totalKm, 1)} <span className="text-base font-medium text-slate-500">km</span>
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-2">
            <span className="font-mono-num">{formatCurrency(stats.revenuePerKm)}/km</span> bruto ·{' '}
            <span className="font-mono-num">{formatDuration(stats.totalMinutes)}</span>
          </p>
        </div>
      </div>

      {/* Goals & Quick Actions */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 lg:col-span-2">
          <div className="flex items-center justify-between mb-4">
            <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">Metas de lucro líquido</h2>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="text-xs font-medium text-emerald-600 dark:text-emerald-400 hover:underline cursor-pointer"
            >
              Ajustar metas
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-6">
            <div>
              <div className="flex items-baseline justify-between text-xs mb-2">
                <span className="text-slate-600 dark:text-slate-400">Hoje</span>
                <span className="font-mono-num font-semibold text-slate-900 dark:text-white">
                  {formatCurrency(stats.todayNet)} / {formatCurrency(profile.dailyGoal)}
                </span>
              </div>
              <div className="h-2.5 w-full rounded-full bg-slate-100 dark:bg-[#1C2532] overflow-hidden">
                <div
                  className="h-full rounded-full bg-emerald-500 transition-all duration-300"
                  style={{ width: `${dailyPct}%` }}
                />
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5">
                <span className="font-mono-num">{formatNumber(dailyPct, 0)}%</span> da meta diária
                {stats.todayRevenue > 0 ? ` · Bruto ${formatCurrency(stats.todayRevenue)}` : ''}
              </p>
            </div>
            <div>
              <div className="flex items-baseline justify-between text-xs mb-2">
                <span className="text-slate-600 dark:text-slate-400">Mês atual</span>
                <span className="font-mono-num font-semibold text-slate-900 dark:text-white">
                  {formatCurrency(stats.monthNet)} / {formatCurrency(profile.monthlyGoal)}
                </span>
              </div>
              <div className="h-2.5 w-full rounded-full bg-slate-100 dark:bg-[#1C2532] overflow-hidden">
                <div
                  className="h-full rounded-full bg-sky-500 transition-all duration-300"
                  style={{ width: `${monthlyPct}%` }}
                />
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5">
                <span className="font-mono-num">{formatNumber(monthlyPct, 0)}%</span> da meta mensal
              </p>
            </div>
          </div>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 flex flex-col justify-between">
          <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white mb-3">Ações rápidas</h2>
          <div className="grid grid-cols-2 gap-2.5">
            <button
              type="button"
              onClick={() => onNavigate('copilot')}
              className="min-h-[44px] px-3 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Radar className="w-4 h-4 shrink-0" />
              Avaliar oferta
            </button>
            <button
              type="button"
              onClick={() => onNavigate('rides')}
              className="min-h-[44px] px-3 py-2 rounded-xl border border-slate-200 dark:border-[#232E3E] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-slate-800 dark:text-slate-200 text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Plus className="w-4 h-4 shrink-0" />
              Corrida
            </button>
            <button
              type="button"
              onClick={() => onNavigate('expenses')}
              className="min-h-[44px] px-3 py-2 rounded-xl border border-slate-200 dark:border-[#232E3E] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-slate-800 dark:text-slate-200 text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Receipt className="w-4 h-4 shrink-0" />
              Despesa
            </button>
            <button
              type="button"
              onClick={() => onNavigate('shifts')}
              className="min-h-[44px] px-3 py-2 rounded-xl border border-slate-200 dark:border-[#232E3E] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-slate-800 dark:text-slate-200 text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap"
            >
              <Route className="w-4 h-4 shrink-0" />
              Turno km
            </button>
          </div>
        </div>
      </div>

      {/* Charts Row */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 lg:col-span-2">
          <div className="flex flex-wrap items-baseline justify-between gap-2 mb-5">
            <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
              Ganhos, despesas e lucro por dia
            </h2>
            <div className="flex items-center gap-4 text-xs text-slate-500 dark:text-slate-400">
              <span>Ganhos (verde)</span>
              <span>Despesas (vermelho)</span>
            </div>
          </div>

          {stats.chartData.length === 0 ? (
            <div className="h-[240px] flex items-center justify-center text-sm text-slate-500 dark:text-slate-400 border border-dashed border-slate-200 dark:border-[#232E3E] rounded-xl">
              Registre corridas ou despesas neste período para visualizar o gráfico.
            </div>
          ) : (
            <div className="h-[250px] w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={stats.chartData} margin={{ top: 4, right: 6, left: -12, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke={gridColor} vertical={false} />
                  <XAxis dataKey="label" tick={{ fill: axisColor, fontSize: 11 }} axisLine={false} tickLine={false} />
                  <YAxis
                    tick={{ fill: axisColor, fontSize: 11 }}
                    axisLine={false}
                    tickLine={false}
                    tickFormatter={(v: number) => `R$${v}`}
                  />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: tooltipBg,
                      borderColor: tooltipBorder,
                      borderRadius: '12px',
                      fontSize: '12px',
                      color: darkMode ? '#F1F5F9' : '#0F172A',
                    }}
                    formatter={(value, name) => [
                      formatCurrency(Number(value) || 0),
                      name === 'ganhos' ? 'Ganhos' : name === 'despesas' ? 'Despesas' : 'Lucro',
                    ]}
                  />
                  <Bar dataKey="ganhos" fill="#10B981" radius={[6, 6, 0, 0]} maxBarSize={32} />
                  <Bar dataKey="despesas" fill="#EF4444" radius={[6, 6, 0, 0]} maxBarSize={32} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 flex flex-col justify-between gap-5">
          <div>
            <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white mb-4">
              Distribuição de despesas
            </h2>
            {stats.categoryBreakdown.length === 0 ? (
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Nenhuma despesa registrada neste período.
              </p>
            ) : (
              <div className="space-y-3.5">
                {stats.categoryBreakdown.map((item) => (
                  <div key={item.category}>
                    <div className="flex items-baseline justify-between text-xs mb-1">
                      <span className="text-slate-700 dark:text-slate-300">{item.label}</span>
                      <span className="font-mono-num text-slate-900 dark:text-white font-medium">
                        {formatCurrency(item.amount)} · {formatNumber(item.pct, 0)}%
                      </span>
                    </div>
                    <div className="h-1.5 w-full rounded-full bg-slate-100 dark:bg-[#1C2532] overflow-hidden">
                      <div
                        className="h-full rounded-full bg-slate-700 dark:bg-slate-300"
                        style={{ width: `${Math.max(4, item.pct)}%` }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="border-t border-slate-200 dark:border-[#232E3E] pt-4">
            <p className="text-xs font-medium text-slate-500 dark:text-slate-400 mb-2">
              Qualidade das corridas no período
            </p>
            <div className="grid grid-cols-3 gap-2 text-center">
              <div className="rounded-xl bg-emerald-500/10 py-2">
                <div className="font-mono-num text-base font-bold text-emerald-700 dark:text-emerald-400">
                  {stats.ratingCounts.green}
                </div>
                <div className="text-[11px] text-emerald-700 dark:text-emerald-400">Verdes</div>
              </div>
              <div className="rounded-xl bg-amber-500/10 py-2">
                <div className="font-mono-num text-base font-bold text-amber-700 dark:text-amber-400">
                  {stats.ratingCounts.yellow}
                </div>
                <div className="text-[11px] text-amber-700 dark:text-amber-400">Amarelas</div>
              </div>
              <div className="rounded-xl bg-red-500/10 py-2">
                <div className="font-mono-num text-base font-bold text-red-700 dark:text-red-400">
                  {stats.ratingCounts.red}
                </div>
                <div className="text-[11px] text-red-700 dark:text-red-400">Vermelhas</div>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Bottom Row: Recent Rides + Map Shortcuts */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 lg:col-span-2">
          <div className="flex items-center justify-between mb-4">
            <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">Últimas corridas</h2>
            <button
              type="button"
              onClick={() => onNavigate('rides')}
              className="text-xs font-medium text-emerald-600 dark:text-emerald-400 hover:underline inline-flex items-center gap-1 cursor-pointer"
            >
              Ver histórico completo
              <ArrowUpRight className="w-3.5 h-3.5" />
            </button>
          </div>
          {stats.recentRides.length === 0 ? (
            <p className="text-sm text-slate-500 dark:text-slate-400 py-6 text-center">
              Nenhuma corrida registrada ainda.
            </p>
          ) : (
            <div className="divide-y divide-slate-100 dark:divide-[#1F2937]">
              {stats.recentRides.map((ride) => (
                <div key={ride.id} className="py-3 flex items-center justify-between gap-4">
                  <div className="min-w-0">
                    <div className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                      {ride.destination || ride.origin || `${PLATFORM_LABELS[ride.platform]} · Corrida registrada`}
                    </div>
                    <div className="text-xs text-slate-500 dark:text-slate-400 mt-0.5 flex flex-wrap items-center gap-x-2">
                      <span>{PLATFORM_LABELS[ride.platform]}</span>
                      <span aria-hidden="true">·</span>
                      <span>{formatDateBR(ride.date)}</span>
                      <span aria-hidden="true">·</span>
                      <span className="font-mono-num">
                        {formatNumber(ride.tripDistanceKm + ride.pickupDistanceKm, 1)} km
                      </span>
                      <span aria-hidden="true">·</span>
                      <span
                        className={
                          ride.rating === 'green'
                            ? 'text-emerald-600 dark:text-emerald-400 font-medium'
                            : ride.rating === 'yellow'
                              ? 'text-amber-600 dark:text-amber-400 font-medium'
                              : 'text-red-600 dark:text-red-400 font-medium'
                        }
                      >
                        {RATING_LABELS[ride.rating]}
                      </span>
                    </div>
                  </div>
                  <div className="text-right shrink-0">
                    <div className="font-mono-num text-sm font-bold text-slate-900 dark:text-white">
                      {formatCurrency(ride.fare + ride.tip)}
                    </div>
                    <div className="font-mono-num text-[11px] text-slate-500 dark:text-slate-400">
                      {formatCurrency(ride.pricePerKm)}/km
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white mb-1">Atalhos no mapa</h2>
          <p className="text-xs text-slate-500 dark:text-slate-400 mb-4">
            Abrindo via {profile.preferredMapApp === 'waze' ? 'Waze' : 'Google Maps'}
          </p>
          <div className="divide-y divide-slate-100 dark:divide-[#1F2937]">
            {QUICK_MAP_SHORTCUTS.map((sc) => (
              <a
                key={sc.id}
                href={buildMapSearchUrl(sc.query, profile.preferredMapApp)}
                target="_blank"
                rel="noopener noreferrer"
                className="min-h-[44px] py-2.5 flex items-center justify-between text-sm text-slate-800 dark:text-slate-200 hover:text-emerald-600 dark:hover:text-emerald-400 transition-colors"
              >
                <span>{sc.label}</span>
                <ExternalLink className="w-4 h-4 text-slate-400 shrink-0" />
              </a>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
