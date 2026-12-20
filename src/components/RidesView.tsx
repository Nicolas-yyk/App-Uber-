import { useMemo, useState } from 'react';
import { Camera, Navigation, Plus, Search, Trash2, X } from 'lucide-react';
import type {
  DriverProfile,
  RidePlatform,
  RideRecord,
  RideStatus,
  SemaphoreRating,
} from '../types/models';
import {
  evaluateRideOffer,
  formatCurrency,
  formatDateBR,
  formatNumber,
  PLATFORM_LABELS,
  RATING_LABELS,
  todayISODate,
} from '../lib/calculations';
import { buildMapRouteUrl } from '../lib/maps';
import { deleteScreenshotLocal, getScreenshotLocal } from '../lib/screenshotStore';

interface RidesViewProps {
  profile: DriverProfile;
  rides: RideRecord[];
  effectiveCostPerKm: number;
  onAddRide: (payload: Omit<RideRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>) => Promise<void>;
  onUpdateStatus: (ride: RideRecord, status: RideStatus) => Promise<void>;
  onDeleteRide: (rideId: string) => Promise<void>;
}

function parseDec(val: string): number {
  const normalized = val.replace(/\./g, '').replace(',', '.');
  const n = Number(val.includes(',') && val.includes('.') ? normalized : val.replace(',', '.'));
  return Number.isFinite(n) && n >= 0 ? n : 0;
}

export function RidesView({
  profile,
  rides,
  effectiveCostPerKm,
  onAddRide,
  onUpdateStatus,
  onDeleteRide,
}: RidesViewProps) {
  const [search, setSearch] = useState('');
  const [ratingFilter, setRatingFilter] = useState<'all' | SemaphoreRating>('all');
  const [platformFilter, setPlatformFilter] = useState<'all' | RidePlatform>('all');
  const [showForm, setShowForm] = useState(false);

  // Manual entry state
  const [date, setDate] = useState(todayISODate());
  const [platform, setPlatform] = useState<RidePlatform>('uber');
  const [fare, setFare] = useState('');
  const [tip, setTip] = useState('');
  const [tripKm, setTripKm] = useState('');
  const [pickupKm, setPickupKm] = useState('');
  const [tripMin, setTripMin] = useState('');
  const [origin, setOrigin] = useState('');
  const [destination, setDestination] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  // Screenshot viewer modal
  const [activeShot, setActiveShot] = useState<{ title: string; url: string | null; missing: boolean } | null>(null);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return rides.filter((r) => {
      if (ratingFilter !== 'all' && r.rating !== ratingFilter) return false;
      if (platformFilter !== 'all' && r.platform !== platformFilter) return false;
      if (q) {
        const hay = `${r.origin} ${r.destination} ${r.notes} ${PLATFORM_LABELS[r.platform]} ${r.date}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [rides, search, ratingFilter, platformFilter]);

  const totals = useMemo(() => {
    const completed = filtered.filter((r) => r.status !== 'rejected');
    return {
      count: completed.length,
      revenue: completed.reduce((s, r) => s + r.fare + r.tip, 0),
      profit: completed.reduce((s, r) => s + r.netProfit, 0),
      km: completed.reduce((s, r) => s + r.tripDistanceKm + r.pickupDistanceKm, 0),
    };
  }, [filtered]);

  const handleOpenShot = async (ride: RideRecord) => {
    const url = await getScreenshotLocal(ride.id);
    setActiveShot({
      title: `${PLATFORM_LABELS[ride.platform]} · ${formatCurrency(ride.fare)} · ${formatDateBR(ride.date)}`,
      url,
      missing: !url,
    });
  };

  const handleDelete = async (rideId: string) => {
    await deleteScreenshotLocal(rideId);
    await onDeleteRide(rideId);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const fareVal = parseDec(fare);
    const tipVal = parseDec(tip);
    const kmVal = parseDec(tripKm);
    const pickupKmVal = parseDec(pickupKm);
    const minVal = parseDec(tripMin);

    if (fareVal <= 0 || kmVal <= 0 || minVal <= 0) {
      setFormError('Informe valor, distância (km) e tempo (min) maiores que zero.');
      return;
    }

    setFormError(null);
    setSaving(true);
    try {
      const ev = evaluateRideOffer(
        {
          fare: fareVal,
          tip: tipVal,
          tripDistanceKm: kmVal,
          pickupDistanceKm: pickupKmVal,
          tripDurationMin: minVal,
          pickupDurationMin: 0,
        },
        profile,
        effectiveCostPerKm,
      );
      await onAddRide({
        platform,
        date,
        fare: fareVal,
        tip: tipVal,
        tripDistanceKm: kmVal,
        pickupDistanceKm: pickupKmVal,
        tripDurationMin: Math.max(1, Math.round(minVal)),
        pickupDurationMin: 0,
        costPerKmUsed: effectiveCostPerKm,
        netProfit: ev.netProfit,
        pricePerKm: ev.pricePerKm,
        pricePerHour: ev.pricePerHour,
        rating: ev.rating,
        status: 'completed',
        origin,
        destination,
        passengerRating: 0,
        notes,
        hasLocalScreenshot: false,
        source: 'manual',
      });
      setFare('');
      setTip('');
      setTripKm('');
      setPickupKm('');
      setTripMin('');
      setOrigin('');
      setDestination('');
      setNotes('');
      setShowForm(false);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Histórico de corridas
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            {totals.count} concluídas · Bruto{' '}
            <span className="font-mono-num">{formatCurrency(totals.revenue)}</span> · Lucro est.{' '}
            <span className="font-mono-num">{formatCurrency(totals.profit)}</span> ·{' '}
            <span className="font-mono-num">{formatNumber(totals.km, 1)} km</span>
          </p>
        </div>

        <button
          type="button"
          onClick={() => setShowForm((v) => !v)}
          className="min-h-[44px] px-5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors cursor-pointer whitespace-nowrap self-start sm:self-auto"
        >
          {showForm ? <X className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
          {showForm ? 'Fechar formulário' : 'Nova corrida'}
        </button>
      </div>

      {/* Inline Add Form */}
      {showForm && (
        <form
          onSubmit={handleSubmit}
          className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 space-y-4"
        >
          <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">
            Registrar corrida manualmente
          </h2>

          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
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
              <span className="text-xs text-slate-600 dark:text-slate-400">App</span>
              <select
                value={platform}
                onChange={(e) => setPlatform(e.target.value as RidePlatform)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              >
                {(['uber', '99', 'indrive', 'particular', 'outro'] as RidePlatform[]).map((p) => (
                  <option key={p} value={p}>
                    {PLATFORM_LABELS[p]}
                  </option>
                ))}
              </select>
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Valor (R$)</span>
              <input
                type="text"
                inputMode="decimal"
                placeholder="25,00"
                value={fare}
                onChange={(e) => setFare(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Gorjeta (R$)</span>
              <input
                type="text"
                inputMode="decimal"
                placeholder="0,00"
                value={tip}
                onChange={(e) => setTip(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Viagem (km)</span>
              <input
                type="text"
                inputMode="decimal"
                placeholder="10,2"
                value={tripKm}
                onChange={(e) => setTripKm(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Tempo (min)</span>
              <input
                type="text"
                inputMode="numeric"
                placeholder="22"
                value={tripMin}
                onChange={(e) => setTripMin(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Busca (km)</span>
              <input
                type="text"
                inputMode="decimal"
                placeholder="1,0"
                value={pickupKm}
                onChange={(e) => setPickupKm(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Origem</span>
              <input
                type="text"
                maxLength={120}
                value={origin}
                onChange={(e) => setOrigin(e.target.value)}
                placeholder="Bairro ou endereço"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Destino</span>
              <input
                type="text"
                maxLength={120}
                value={destination}
                onChange={(e) => setDestination(e.target.value)}
                placeholder="Bairro ou endereço"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Observação</span>
              <input
                type="text"
                maxLength={300}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Opcional"
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              />
            </label>
          </div>

          {formError && <p className="text-xs text-red-600 dark:text-red-400">{formError}</p>}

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
              {saving ? 'Salvando...' : 'Salvar corrida'}
            </button>
          </div>
        </form>
      )}

      {/* Filters */}
      <div className="flex flex-col md:flex-row gap-3">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Buscar por bairro, app ou observação..."
            className="w-full min-h-[42px] pl-10 pr-4 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex items-center p-1 rounded-xl bg-slate-200/70 dark:bg-[#131A23] border border-slate-200 dark:border-[#232E3E]">
            {(
              [
                { id: 'all', label: 'Todas' },
                { id: 'green', label: 'Verdes' },
                { id: 'yellow', label: 'Amarelas' },
                { id: 'red', label: 'Vermelhas' },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                onClick={() => setRatingFilter(opt.id)}
                className={`min-h-[34px] px-3 rounded-lg text-xs font-semibold transition-colors cursor-pointer whitespace-nowrap ${
                  ratingFilter === opt.id
                    ? 'bg-white dark:bg-[#232E3E] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-600 dark:text-slate-400'
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>

          <select
            value={platformFilter}
            onChange={(e) => setPlatformFilter(e.target.value as 'all' | RidePlatform)}
            className="min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-xs font-semibold text-slate-800 dark:text-slate-200"
            aria-label="Filtrar por aplicativo"
          >
            <option value="all">Todos os apps</option>
            <option value="uber">Uber</option>
            <option value="99">99</option>
            <option value="indrive">inDrive</option>
            <option value="particular">Particular</option>
          </select>
        </div>
      </div>

      {/* Table / List */}
      <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl overflow-hidden">
        {filtered.length === 0 ? (
          <div className="p-10 text-center">
            <p className="text-sm font-medium text-slate-700 dark:text-slate-300">
              Nenhuma corrida encontrada com estes filtros.
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
              Use o Modo Copiloto ou o botão acima para adicionar sua primeira corrida.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-slate-200 dark:border-[#232E3E] text-xs text-slate-500 dark:text-slate-400">
                  <th className="py-3 px-4 font-medium">Corrida</th>
                  <th className="py-3 px-4 font-medium">Semáforo</th>
                  <th className="py-3 px-4 font-medium text-right">Valor</th>
                  <th className="py-3 px-4 font-medium text-right">R$/km</th>
                  <th className="py-3 px-4 font-medium text-right">R$/h</th>
                  <th className="py-3 px-4 font-medium text-right">Lucro líq.</th>
                  <th className="py-3 px-4 font-medium text-right">Ações</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-[#1F2937] text-sm">
                {filtered.map((ride) => (
                  <tr
                    key={ride.id}
                    className={`hover:bg-slate-50 dark:hover:bg-[#18202B] transition-colors ${
                      ride.status === 'rejected' ? 'opacity-65' : ''
                    }`}
                  >
                    <td className="py-3 px-4 min-w-[200px]">
                      <div className="font-medium text-slate-900 dark:text-slate-100 truncate max-w-[260px]">
                        {ride.destination || ride.origin || `${PLATFORM_LABELS[ride.platform]} · Corrida`}
                      </div>
                      <div className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                        {PLATFORM_LABELS[ride.platform]} · {formatDateBR(ride.date)} ·{' '}
                        <span className="font-mono-num">
                          {formatNumber(ride.tripDistanceKm + ride.pickupDistanceKm, 1)} km
                        </span>{' '}
                        ·{' '}
                        <span className="font-mono-num">
                          {ride.tripDurationMin + ride.pickupDurationMin} min
                        </span>
                        {ride.status === 'rejected' ? ' · Recusada' : ''}
                      </div>
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap">
                      <span
                        className={`text-xs font-semibold ${
                          ride.rating === 'green'
                            ? 'text-emerald-600 dark:text-emerald-400'
                            : ride.rating === 'yellow'
                              ? 'text-amber-600 dark:text-amber-400'
                              : 'text-red-600 dark:text-red-400'
                        }`}
                      >
                        {RATING_LABELS[ride.rating]}
                      </span>
                    </td>
                    <td className="py-3 px-4 text-right font-mono-num font-semibold text-slate-900 dark:text-white whitespace-nowrap">
                      {formatCurrency(ride.fare + ride.tip)}
                    </td>
                    <td className="py-3 px-4 text-right font-mono-num text-slate-700 dark:text-slate-300 whitespace-nowrap">
                      {formatCurrency(ride.pricePerKm)}
                    </td>
                    <td className="py-3 px-4 text-right font-mono-num text-slate-700 dark:text-slate-300 whitespace-nowrap">
                      {formatCurrency(ride.pricePerHour)}
                    </td>
                    <td
                      className={`py-3 px-4 text-right font-mono-num font-medium whitespace-nowrap ${
                        ride.netProfit < 0
                          ? 'text-red-600 dark:text-red-400'
                          : 'text-emerald-600 dark:text-emerald-400'
                      }`}
                    >
                      {formatCurrency(ride.netProfit)}
                    </td>
                    <td className="py-3 px-4 text-right whitespace-nowrap">
                      <div className="inline-flex items-center gap-1">
                        {ride.hasLocalScreenshot && (
                          <button
                            type="button"
                            onClick={() => void handleOpenShot(ride)}
                            className="w-9 h-9 rounded-lg hover:bg-slate-200/70 dark:hover:bg-[#232E3E] text-slate-600 dark:text-slate-300 inline-flex items-center justify-center cursor-pointer"
                            title="Ver captura de tela"
                            aria-label="Ver captura de tela"
                          >
                            <Camera className="w-4 h-4" />
                          </button>
                        )}
                        {(ride.origin || ride.destination) && (
                          <a
                            href={buildMapRouteUrl(ride.origin, ride.destination, profile.preferredMapApp)}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="w-9 h-9 rounded-lg hover:bg-slate-200/70 dark:hover:bg-[#232E3E] text-slate-600 dark:text-slate-300 inline-flex items-center justify-center"
                            title="Abrir rota no mapa"
                            aria-label="Abrir rota no mapa"
                          >
                            <Navigation className="w-4 h-4" />
                          </a>
                        )}
                        <button
                          type="button"
                          onClick={() =>
                            void onUpdateStatus(
                              ride,
                              ride.status === 'rejected' ? 'completed' : 'rejected',
                            )
                          }
                          className="min-h-[34px] px-2.5 rounded-lg text-[11px] font-medium border border-slate-200 dark:border-[#232E3E] text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-[#232E3E] cursor-pointer"
                        >
                          {ride.status === 'rejected' ? 'Aceitar' : 'Recusar'}
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleDelete(ride.id)}
                          className="w-9 h-9 rounded-lg hover:bg-red-500/10 text-slate-400 hover:text-red-500 inline-flex items-center justify-center cursor-pointer"
                          title="Excluir corrida"
                          aria-label="Excluir corrida"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Screenshot Modal */}
      {activeShot && (
        <div
          className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-center justify-center p-4"
          onClick={() => setActiveShot(null)}
        >
          <div
            className="bg-white dark:bg-[#131A23] border border-slate-200 dark:border-[#232E3E] rounded-2xl max-w-lg w-full overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between px-5 py-3.5 border-b border-slate-200 dark:border-[#232E3E]">
              <h3 className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                {activeShot.title}
              </h3>
              <button
                type="button"
                onClick={() => setActiveShot(null)}
                className="w-8 h-8 rounded-lg hover:bg-slate-100 dark:hover:bg-[#232E3E] flex items-center justify-center cursor-pointer"
                aria-label="Fechar"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-5 flex items-center justify-center min-h-[240px]">
              {activeShot.url ? (
                <img
                  src={activeShot.url}
                  alt="Captura de tela salva da oferta"
                  className="max-h-[70vh] w-auto rounded-xl border border-slate-200 dark:border-[#232E3E]"
                />
              ) : (
                <p className="text-sm text-slate-500 dark:text-slate-400 text-center">
                  Esta captura foi salva apenas localmente no dispositivo original onde foi enviada.
                </p>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
