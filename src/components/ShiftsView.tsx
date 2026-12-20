import { useEffect, useMemo, useState } from 'react';
import { Play, Plus, Square, Trash2, X } from 'lucide-react';
import type { RideRecord, ShiftPlatform, ShiftRecord } from '../types/models';
import {
  formatCurrency,
  formatDateBR,
  formatDuration,
  formatNumber,
  todayISODate,
} from '../lib/calculations';

interface ShiftsViewProps {
  shifts: ShiftRecord[];
  rides: RideRecord[];
  onAddShift: (payload: Omit<ShiftRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>) => Promise<void>;
  onDeleteShift: (shiftId: string) => Promise<void>;
}

const ACTIVE_SHIFT_KEY = 'rotalucro_active_shift_v1';

interface ActiveShiftDraft {
  startedAt: number;
  startKm: string;
  platform: ShiftPlatform;
}

const SHIFT_PLATFORM_LABELS: Record<ShiftPlatform, string> = {
  uber: 'Uber',
  '99': '99',
  indrive: 'inDrive',
  misto: 'Misto',
};

function parseDec(val: string): number {
  const normalized = val.replace(/\./g, '').replace(',', '.');
  const n = Number(val.includes(',') && val.includes('.') ? normalized : val.replace(',', '.'));
  return Number.isFinite(n) && n >= 0 ? n : 0;
}

export function ShiftsView({ shifts, rides, onAddShift, onDeleteShift }: ShiftsViewProps) {
  const [activeShift, setActiveShift] = useState<ActiveShiftDraft | null>(() => {
    try {
      const raw = localStorage.getItem(ACTIVE_SHIFT_KEY);
      return raw ? (JSON.parse(raw) as ActiveShiftDraft) : null;
    } catch {
      return null;
    }
  });
  const [elapsedSec, setElapsedSec] = useState(0);
  const [timerStartKm, setTimerStartKm] = useState('');
  const [timerEndKm, setTimerEndKm] = useState('');
  const [timerPlatform, setTimerPlatform] = useState<ShiftPlatform>('misto');

  const [showForm, setShowForm] = useState(false);
  const [date, setDate] = useState(todayISODate());
  const [startKm, setStartKm] = useState('');
  const [endKm, setEndKm] = useState('');
  const [hours, setHours] = useState('8');
  const [platform, setPlatform] = useState<ShiftPlatform>('misto');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!activeShift) {
      setElapsedSec(0);
      return;
    }
    const tick = () => setElapsedSec(Math.max(0, Math.floor((Date.now() - activeShift.startedAt) / 1000)));
    tick();
    const id = window.setInterval(tick, 1000);
    return () => window.clearInterval(id);
  }, [activeShift]);

  const stats = useMemo(() => {
    const totalShiftKm = shifts.reduce((s, sh) => s + sh.totalKm, 0);
    const totalShiftMin = shifts.reduce((s, sh) => s + sh.durationMinutes, 0);
    const rideKm = rides
      .filter((r) => r.status !== 'rejected')
      .reduce((s, r) => s + r.tripDistanceKm, 0);
    const deadKm = Math.max(0, totalShiftKm - rideKm);
    const deadPct = totalShiftKm > 0 ? (deadKm / totalShiftKm) * 100 : 0;
    const lastOdo = shifts.reduce((max, sh) => Math.max(max, sh.endKm), 0);
    const grossTotal = rides
      .filter((r) => r.status !== 'rejected')
      .reduce((s, r) => s + r.fare + r.tip, 0);
    const revPerKm = totalShiftKm > 0 ? grossTotal / totalShiftKm : 0;
    return { totalShiftKm, totalShiftMin, deadKm, deadPct, lastOdo, revPerKm };
  }, [shifts, rides]);

  const handleStartShift = () => {
    const startVal = timerStartKm.trim() || (stats.lastOdo > 0 ? String(stats.lastOdo) : '');
    const draft: ActiveShiftDraft = {
      startedAt: Date.now(),
      startKm: startVal,
      platform: timerPlatform,
    };
    setActiveShift(draft);
    localStorage.setItem(ACTIVE_SHIFT_KEY, JSON.stringify(draft));
    setError(null);
  };

  const handleStopShift = async () => {
    if (!activeShift) return;
    const sKm = parseDec(activeShift.startKm);
    const eKm = parseDec(timerEndKm);
    if (eKm < sKm) {
      setError('O km final precisa ser maior ou igual ao km inicial.');
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const minutes = Math.max(1, Math.round(elapsedSec / 60));
      await onAddShift({
        date: todayISODate(),
        startKm: sKm,
        endKm: eKm > 0 ? eKm : sKm,
        totalKm: eKm > sKm ? eKm - sKm : 0,
        durationMinutes: minutes,
        platform: activeShift.platform,
        notes: 'Registrado via cronômetro de turno',
      });
      setActiveShift(null);
      setTimerEndKm('');
      localStorage.removeItem(ACTIVE_SHIFT_KEY);
    } finally {
      setSaving(false);
    }
  };

  const handleManualSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const sKm = parseDec(startKm);
    const eKm = parseDec(endKm);
    const hVal = parseDec(hours);
    if (eKm < sKm) {
      setError('O km final deve ser maior ou igual ao km inicial.');
      return;
    }
    if (hVal <= 0) {
      setError('Informe as horas trabalhadas.');
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await onAddShift({
        date,
        startKm: sKm,
        endKm: eKm,
        totalKm: Math.max(0, eKm - sKm),
        durationMinutes: Math.max(1, Math.round(hVal * 60)),
        platform,
        notes,
      });
      setStartKm(String(eKm));
      setEndKm('');
      setNotes('');
      setShowForm(false);
    } finally {
      setSaving(false);
    }
  };

  const formatTimer = (sec: number) => {
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Quilometragem e turnos
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            Controle o odômetro para medir seu custo real por km e o tempo na rua.
          </p>
        </div>

        <button
          type="button"
          onClick={() => {
            if (!startKm && stats.lastOdo > 0) setStartKm(String(stats.lastOdo));
            setShowForm((v) => !v);
          }}
          className="min-h-[44px] px-5 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] hover:bg-slate-50 dark:hover:bg-[#1C2532] text-slate-900 dark:text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors cursor-pointer whitespace-nowrap self-start sm:self-auto"
        >
          {showForm ? <X className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
          {showForm ? 'Fechar' : 'Registrar turno'}
        </button>
      </div>

      {/* Live Shift Stopwatch */}
      <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-6">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-5">
          <div>
            <p className="text-xs font-medium text-slate-500 dark:text-slate-400">
              {activeShift ? 'Turno em andamento' : 'Cronômetro de turno'}
            </p>
            <div className="font-mono-num text-3xl sm:text-4xl font-bold text-slate-900 dark:text-white mt-1 tracking-tight">
              {formatTimer(elapsedSec)}
            </div>
            {activeShift && (
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Início no odômetro:{' '}
                <span className="font-mono-num">{activeShift.startKm || '0'} km</span> ·{' '}
                {SHIFT_PLATFORM_LABELS[activeShift.platform]}
              </p>
            )}
          </div>

          {!activeShift ? (
            <div className="flex flex-wrap items-end gap-3">
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Km inicial</span>
                <input
                  type="text"
                  inputMode="numeric"
                  value={timerStartKm}
                  onChange={(e) => setTimerStartKm(e.target.value)}
                  placeholder={stats.lastOdo > 0 ? String(stats.lastOdo) : '54200'}
                  className="mt-1 w-32 min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
                />
              </label>
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">App</span>
                <select
                  value={timerPlatform}
                  onChange={(e) => setTimerPlatform(e.target.value as ShiftPlatform)}
                  className="mt-1 min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
                >
                  <option value="misto">Misto</option>
                  <option value="uber">Uber</option>
                  <option value="99">99</option>
                  <option value="indrive">inDrive</option>
                </select>
              </label>
              <button
                type="button"
                onClick={handleStartShift}
                className="min-h-[44px] px-5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors"
              >
                <Play className="w-4 h-4" />
                Iniciar turno
              </button>
            </div>
          ) : (
            <div className="flex flex-wrap items-end gap-3">
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Km final</span>
                <input
                  type="text"
                  inputMode="numeric"
                  value={timerEndKm}
                  onChange={(e) => setTimerEndKm(e.target.value)}
                  placeholder="54380"
                  className="mt-1 w-32 min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
                />
              </label>
              <button
                type="button"
                disabled={saving}
                onClick={() => void handleStopShift()}
                className="min-h-[44px] px-5 rounded-xl bg-red-600 hover:bg-red-500 text-white text-sm font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors disabled:opacity-60"
              >
                <Square className="w-4 h-4" />
                Encerrar e salvar
              </button>
            </div>
          )}
        </div>
        {error && <p className="mt-3 text-xs text-red-600 dark:text-red-400">{error}</p>}
      </div>

      {/* KPI Row */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Total nos turnos</p>
          <p className="font-mono-num text-2xl font-bold text-slate-900 dark:text-white mt-1.5">
            {formatNumber(stats.totalShiftKm, 1)} km
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            {formatDuration(stats.totalShiftMin)} trabalhados
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Km rodado vazio (estimado)</p>
          <p className="font-mono-num text-2xl font-bold text-slate-900 dark:text-white mt-1.5">
            {formatNumber(stats.deadPct, 0)}%
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            <span className="font-mono-num">{formatNumber(stats.deadKm, 1)} km</span> fora de corrida
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Último odômetro</p>
          <p className="font-mono-num text-2xl font-bold text-slate-900 dark:text-white mt-1.5">
            {formatNumber(stats.lastOdo, 0)} km
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Receita/km nos turnos: <span className="font-mono-num">{formatCurrency(stats.revPerKm)}</span>
          </p>
        </div>
      </div>

      {/* Manual Shift Form */}
      {showForm && (
        <form
          onSubmit={handleManualSubmit}
          className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 space-y-4"
        >
          <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
            Adicionar turno manualmente
          </h2>
          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Data</span>
              <input
                type="date"
                value={date}
                onChange={(e) => setDate(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Km inicial</span>
              <input
                type="text"
                inputMode="numeric"
                value={startKm}
                onChange={(e) => setStartKm(e.target.value)}
                placeholder="54200"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Km final</span>
              <input
                type="text"
                inputMode="numeric"
                value={endKm}
                onChange={(e) => setEndKm(e.target.value)}
                placeholder="54410"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Horas</span>
              <input
                type="text"
                inputMode="decimal"
                value={hours}
                onChange={(e) => setHours(e.target.value)}
                placeholder="8"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">App</span>
              <select
                value={platform}
                onChange={(e) => setPlatform(e.target.value as ShiftPlatform)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              >
                <option value="misto">Misto</option>
                <option value="uber">Uber</option>
                <option value="99">99</option>
                <option value="indrive">inDrive</option>
              </select>
            </label>
          </div>
          <label className="block">
            <span className="text-xs text-slate-600 dark:text-slate-400">Observação</span>
            <input
              type="text"
              maxLength={240}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Ex: chuva à noite, bom movimento no aeroporto"
              className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
            />
          </label>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setShowForm(false)}
              className="min-h-[42px] px-4 rounded-xl border border-slate-200 dark:border-[#232E3E] text-xs font-semibold text-slate-700 dark:text-slate-300 cursor-pointer"
            >
              Cancelar
            </button>
            <button
              type="submit"
              disabled={saving}
              className="min-h-[42px] px-5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold cursor-pointer disabled:opacity-60"
            >
              {saving ? 'Salvando...' : 'Salvar turno'}
            </button>
          </div>
        </form>
      )}

      {/* History */}
      <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl overflow-hidden">
        {shifts.length === 0 ? (
          <div className="p-10 text-center">
            <p className="text-sm font-medium text-slate-700 dark:text-slate-300">
              Nenhum turno registrado ainda.
            </p>
          </div>
        ) : (
          <div className="divide-y divide-slate-100 dark:divide-[#1F2937]">
            {shifts.map((sh) => (
              <div
                key={sh.id}
                className="px-5 py-3.5 flex items-center justify-between gap-4 hover:bg-slate-50 dark:hover:bg-[#18202B] transition-colors"
              >
                <div className="min-w-0">
                  <div className="text-sm font-medium text-slate-900 dark:text-slate-100">
                    {formatDateBR(sh.date)} · {SHIFT_PLATFORM_LABELS[sh.platform]}
                  </div>
                  <div className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                    <span className="font-mono-num">
                      {formatNumber(sh.startKm, 0)} → {formatNumber(sh.endKm, 0)} km
                    </span>{' '}
                    · {formatDuration(sh.durationMinutes)}
                    {sh.notes ? ` · ${sh.notes}` : ''}
                  </div>
                </div>
                <div className="flex items-center gap-3 shrink-0">
                  <span className="font-mono-num text-sm font-bold text-slate-900 dark:text-white">
                    {formatNumber(sh.totalKm, 1)} km
                  </span>
                  <button
                    type="button"
                    onClick={() => void onDeleteShift(sh.id)}
                    className="w-9 h-9 rounded-lg hover:bg-red-500/10 text-slate-400 hover:text-red-500 inline-flex items-center justify-center cursor-pointer"
                    aria-label="Excluir turno"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
