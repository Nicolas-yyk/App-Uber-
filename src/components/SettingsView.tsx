import { useState } from 'react';
import { Download, Save, Volume2 } from 'lucide-react';
import type {
  CostPerKmMode,
  DriverProfile,
  ExpenseRecord,
  FuelType,
  MapApp,
  RideRecord,
  ShiftRecord,
} from '../types/models';
import { playSemaphoreChime, speakText } from '../lib/audio';
import { EXPENSE_CATEGORY_LABELS, formatCurrency, PLATFORM_LABELS, RATING_LABELS } from '../lib/calculations';

interface SettingsViewProps {
  profile: DriverProfile;
  rides: RideRecord[];
  expenses: ExpenseRecord[];
  shifts: ShiftRecord[];
  effectiveCostPerKm: number;
  onSaveProfile: (updates: Omit<DriverProfile, 'ownerId' | 'createdAt' | 'updatedAt'>) => Promise<void>;
}

export function SettingsView({
  profile,
  rides,
  expenses,
  shifts,
  effectiveCostPerKm,
  onSaveProfile,
}: SettingsViewProps) {
  const [displayName, setDisplayName] = useState(profile.displayName);
  const [vehicleLabel, setVehicleLabel] = useState(profile.vehicleLabel);
  const [fuelType, setFuelType] = useState<FuelType>(profile.fuelType);
  const [costPerKmMode, setCostPerKmMode] = useState<CostPerKmMode>(profile.costPerKmMode);
  const [manualCostPerKm, setManualCostPerKm] = useState(String(profile.manualCostPerKm));
  const [greenMinPerKm, setGreenMinPerKm] = useState(String(profile.greenMinPerKm));
  const [greenMinPerHour, setGreenMinPerHour] = useState(String(profile.greenMinPerHour));
  const [yellowMinPerKm, setYellowMinPerKm] = useState(String(profile.yellowMinPerKm));
  const [yellowMinPerHour, setYellowMinPerHour] = useState(String(profile.yellowMinPerHour));
  const [minFare, setMinFare] = useState(String(profile.minFare));
  const [minRating, setMinRating] = useState(String(profile.minRating));
  const [dailyGoal, setDailyGoal] = useState(String(profile.dailyGoal));
  const [monthlyGoal, setMonthlyGoal] = useState(String(profile.monthlyGoal));
  const [voiceEnabled, setVoiceEnabled] = useState(profile.voiceEnabled);
  const [chimeEnabled, setChimeEnabled] = useState(profile.chimeEnabled);
  const [voiceRate, setVoiceRate] = useState(profile.voiceRate);
  const [preferredMapApp, setPreferredMapApp] = useState<MapApp>(profile.preferredMapApp);
  const [saving, setSaving] = useState(false);
  const [savedMsg, setSavedMsg] = useState<string | null>(null);

  const toNum = (v: string, fallback: number) => {
    const n = Number(v.replace(',', '.'));
    return Number.isFinite(n) ? n : fallback;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setSavedMsg(null);
    try {
      await onSaveProfile({
        displayName,
        vehicleLabel,
        fuelType,
        costPerKmMode,
        manualCostPerKm: toNum(manualCostPerKm, 0.78),
        greenMinPerKm: toNum(greenMinPerKm, 2.0),
        greenMinPerHour: toNum(greenMinPerHour, 45),
        yellowMinPerKm: toNum(yellowMinPerKm, 1.5),
        yellowMinPerHour: toNum(yellowMinPerHour, 32),
        minFare: toNum(minFare, 8),
        minRating: toNum(minRating, 4.65),
        dailyGoal: toNum(dailyGoal, 300),
        monthlyGoal: toNum(monthlyGoal, 6500),
        voiceEnabled,
        chimeEnabled,
        voiceRate,
        preferredMapApp,
      });
      setSavedMsg('Configurações e metas salvas com sucesso.');
    } finally {
      setSaving(false);
    }
  };

  const handleExportCSV = () => {
    const rows: string[] = [
      'Tipo,Data,Categoria/App,Descricao,Valor_BRL,Km,Minutos,Semaforo,Status',
    ];
    for (const r of rides) {
      const desc = `${r.origin} -> ${r.destination}`.replace(/,/g, ' ');
      rows.push(
        `Corrida,${r.date},${PLATFORM_LABELS[r.platform]},${desc},${(r.fare + r.tip).toFixed(2)},${(
          r.tripDistanceKm + r.pickupDistanceKm
        ).toFixed(1)},${r.tripDurationMin + r.pickupDurationMin},${RATING_LABELS[r.rating]},${r.status}`,
      );
    }
    for (const e of expenses) {
      rows.push(
        `Despesa,${e.date},${EXPENSE_CATEGORY_LABELS[e.category]},${e.description.replace(/,/g, ' ')},-${e.amount.toFixed(2)},,,,-`,
      );
    }
    for (const s of shifts) {
      rows.push(
        `Turno,${s.date},${s.platform},${s.notes.replace(/,/g, ' ')},0,${s.totalKm.toFixed(1)},${s.durationMinutes},-,-`,
      );
    }
    const blob = new Blob([rows.join('\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `rotalucro-relatorio-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-6 max-w-4xl">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Metas e copiloto
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            Personalize o semáforo de valores, custo por km, voz e aplicativo de mapa.
          </p>
        </div>

        <button
          type="button"
          onClick={handleExportCSV}
          className="min-h-[42px] px-4 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-xs font-semibold text-slate-800 dark:text-slate-200 inline-flex items-center gap-2 cursor-pointer self-start sm:self-auto"
        >
          <Download className="w-4 h-4" />
          Exportar CSV
        </button>
      </div>

      {/* Semaphore Goals */}
      <section className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-6 space-y-5">
        <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
          Semáforo de valores
        </h2>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
          <label className="block">
            <span className="text-xs font-medium text-emerald-700 dark:text-emerald-400">
              Verde · Mínimo R$/km
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={greenMinPerKm}
              onChange={(e) => setGreenMinPerKm(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs font-medium text-emerald-700 dark:text-emerald-400">
              Verde · Mínimo R$/hora
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={greenMinPerHour}
              onChange={(e) => setGreenMinPerHour(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs font-medium text-slate-600 dark:text-slate-400">
              Valor mínimo da corrida (R$)
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={minFare}
              onChange={(e) => setMinFare(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs font-medium text-amber-700 dark:text-amber-400">
              Amarelo · Mínimo R$/km
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={yellowMinPerKm}
              onChange={(e) => setYellowMinPerKm(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs font-medium text-amber-700 dark:text-amber-400">
              Amarelo · Mínimo R$/hora
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={yellowMinPerHour}
              onChange={(e) => setYellowMinPerHour(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs font-medium text-slate-600 dark:text-slate-400">
              Nota mínima do passageiro
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={minRating}
              onChange={(e) => setMinRating(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
        </div>
        <p className="text-xs text-slate-500 dark:text-slate-400">
          O indicador <span className="font-medium text-slate-700 dark:text-slate-200">R$/Min</span> da barra estilo Gigu usa sua meta de R$/Hora dividida por 60 (verde ≥{' '}
          <span className="font-mono-num">
            {formatCurrency(toNum(greenMinPerHour, 45) / 60)}/min
          </span>{' '}
          · amarelo ≥{' '}
          <span className="font-mono-num">
            {formatCurrency(toNum(yellowMinPerHour, 32) / 60)}/min
          </span>
          ).
        </p>
      </section>

      {/* Voice, Audio & Map */}
      <section className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-6 space-y-5">
        <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
          Áudio, voz e mapa
        </h2>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <label className="flex items-center justify-between gap-4 p-3.5 rounded-xl border border-slate-200 dark:border-[#232E3E] cursor-pointer">
            <div>
              <div className="text-sm font-medium text-slate-900 dark:text-white">Notificação por voz</div>
              <div className="text-xs text-slate-500 dark:text-slate-400">Lê R$/km, R$/h e lucro líquido</div>
            </div>
            <input
              type="checkbox"
              checked={voiceEnabled}
              onChange={(e) => setVoiceEnabled(e.target.checked)}
              className="w-5 h-5 accent-emerald-600"
            />
          </label>

          <label className="flex items-center justify-between gap-4 p-3.5 rounded-xl border border-slate-200 dark:border-[#232E3E] cursor-pointer">
            <div>
              <div className="text-sm font-medium text-slate-900 dark:text-white">Sinal sonoro</div>
              <div className="text-xs text-slate-500 dark:text-slate-400">Bipe distinto por cor do semáforo</div>
            </div>
            <input
              type="checkbox"
              checked={chimeEnabled}
              onChange={(e) => setChimeEnabled(e.target.checked)}
              className="w-5 h-5 accent-emerald-600"
            />
          </label>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <label className="block">
            <span className="text-xs font-medium text-slate-600 dark:text-slate-400">
              Velocidade da voz ({voiceRate.toFixed(2)}x)
            </span>
            <input
              type="range"
              min="0.7"
              max="1.4"
              step="0.05"
              value={voiceRate}
              onChange={(e) => setVoiceRate(Number(e.target.value))}
              className="mt-2 w-full accent-emerald-600"
            />
          </label>

          <label className="block">
            <span className="text-xs font-medium text-slate-600 dark:text-slate-400">
              Aplicativo de mapa preferido
            </span>
            <select
              value={preferredMapApp}
              onChange={(e) => setPreferredMapApp(e.target.value as MapApp)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            >
              <option value="google_maps">Google Maps</option>
              <option value="waze">Waze</option>
            </select>
          </label>
        </div>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => {
              playSemaphoreChime('green');
              window.setTimeout(
                () => speakText('Corrida verde! Dois e cinquenta por quilômetro, lucro líquido de vinte reais.', voiceRate),
                260,
              );
            }}
            className="min-h-[40px] px-3.5 rounded-xl border border-emerald-500/40 text-emerald-700 dark:text-emerald-300 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer"
          >
            <Volume2 className="w-3.5 h-3.5" />
            Testar alerta verde
          </button>
          <button
            type="button"
            onClick={() => playSemaphoreChime('yellow')}
            className="min-h-[40px] px-3.5 rounded-xl border border-amber-500/40 text-amber-700 dark:text-amber-300 text-xs font-semibold cursor-pointer"
          >
            Som amarelo
          </button>
          <button
            type="button"
            onClick={() => playSemaphoreChime('red')}
            className="min-h-[40px] px-3.5 rounded-xl border border-red-500/40 text-red-700 dark:text-red-300 text-xs font-semibold cursor-pointer"
          >
            Som vermelho
          </button>
        </div>
      </section>

      {/* Driver, Vehicle & Financial Goals */}
      <section className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-6 space-y-5">
        <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
          Veículo, custo/km e metas de lucro
        </h2>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Seu nome</span>
            <input
              type="text"
              maxLength={80}
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Veículo</span>
            <input
              type="text"
              maxLength={80}
              value={vehicleLabel}
              onChange={(e) => setVehicleLabel(e.target.value)}
              placeholder="Ex: Onix Plus 2023"
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Combustível principal</span>
            <select
              value={fuelType}
              onChange={(e) => setFuelType(e.target.value as FuelType)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            >
              <option value="gasolina">Gasolina</option>
              <option value="etanol">Etanol</option>
              <option value="gnv">GNV</option>
              <option value="diesel">Diesel</option>
              <option value="hibrido">Híbrido</option>
              <option value="eletrico">Elétrico</option>
            </select>
          </label>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Cálculo de custo/km</span>
            <select
              value={costPerKmMode}
              onChange={(e) => setCostPerKmMode(e.target.value as CostPerKmMode)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            >
              <option value="auto">Automático (gastos ÷ km)</option>
              <option value="manual">Manual fixo</option>
            </select>
          </label>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">
              Custo manual (R$/km)
            </span>
            <input
              type="text"
              inputMode="decimal"
              value={manualCostPerKm}
              onChange={(e) => setManualCostPerKm(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Meta diária (R$)</span>
            <input
              type="text"
              inputMode="decimal"
              value={dailyGoal}
              onChange={(e) => setDailyGoal(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Meta mensal (R$)</span>
            <input
              type="text"
              inputMode="decimal"
              value={monthlyGoal}
              onChange={(e) => setMonthlyGoal(e.target.value)}
              className="mt-1 w-full min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
            />
          </label>
        </div>

        <p className="text-xs text-slate-500 dark:text-slate-400">
          Custo efetivo usado hoje no copiloto:{' '}
          <span className="font-mono-num font-semibold text-slate-900 dark:text-white">
            {formatCurrency(effectiveCostPerKm)}/km
          </span>
        </p>
      </section>

      {savedMsg && (
        <div className="px-4 py-3 rounded-xl border border-emerald-500/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 text-sm">
          {savedMsg}
        </div>
      )}

      <div>
        <button
          type="submit"
          disabled={saving}
          className="min-h-[46px] px-6 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center gap-2 transition-colors cursor-pointer disabled:opacity-60"
        >
          <Save className="w-4 h-4" />
          {saving ? 'Salvando...' : 'Salvar configurações'}
        </button>
      </div>
    </form>
  );
}
