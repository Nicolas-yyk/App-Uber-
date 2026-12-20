import { useMemo, useState } from 'react';
import { Plus, Trash2, X } from 'lucide-react';
import type { ExpenseCategory, ExpenseFuelType, ExpenseRecord } from '../types/models';
import {
  EXPENSE_CATEGORY_LABELS,
  formatCurrency,
  formatDateBR,
  formatNumber,
  todayISODate,
} from '../lib/calculations';

interface ExpensesViewProps {
  expenses: ExpenseRecord[];
  effectiveCostPerKm: number;
  isAutoCostActive: boolean;
  onAddExpense: (payload: Omit<ExpenseRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>) => Promise<void>;
  onDeleteExpense: (expId: string) => Promise<void>;
}

function parseDec(val: string): number {
  const normalized = val.replace(/\./g, '').replace(',', '.');
  const n = Number(val.includes(',') && val.includes('.') ? normalized : val.replace(',', '.'));
  return Number.isFinite(n) && n >= 0 ? n : 0;
}

const CATEGORIES = Object.keys(EXPENSE_CATEGORY_LABELS) as ExpenseCategory[];

export function ExpensesView({
  expenses,
  effectiveCostPerKm,
  isAutoCostActive,
  onAddExpense,
  onDeleteExpense,
}: ExpensesViewProps) {
  const [catFilter, setCatFilter] = useState<'all' | ExpenseCategory>('all');
  const [showForm, setShowForm] = useState(false);

  const [date, setDate] = useState(todayISODate());
  const [category, setCategory] = useState<ExpenseCategory>('combustivel');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [fuelType, setFuelType] = useState<ExpenseFuelType>('gasolina');
  const [fuelLiters, setFuelLiters] = useState('');
  const [fuelPrice, setFuelPrice] = useState('');
  const [odometerKm, setOdometerKm] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const filtered = useMemo(
    () => expenses.filter((e) => (catFilter === 'all' ? true : e.category === catFilter)),
    [expenses, catFilter],
  );

  const summary = useMemo(() => {
    const total = expenses.reduce((s, e) => s + e.amount, 0);
    const fuelOnly = expenses.filter((e) => e.category === 'combustivel');
    const fuelTotal = fuelOnly.reduce((s, e) => s + e.amount, 0);
    const totalLiters = fuelOnly.reduce((s, e) => s + e.fuelLiters, 0);

    // Estimate avg km/L from consecutive fuel fill-ups with odometer
    const withOdo = fuelOnly
      .filter((e) => e.odometerKm > 0 && e.fuelLiters > 0)
      .sort((a, b) => a.odometerKm - b.odometerKm);
    let avgKmPerL = 0;
    if (withOdo.length >= 2) {
      const dist = withOdo[withOdo.length - 1].odometerKm - withOdo[0].odometerKm;
      const litersBetween = withOdo.slice(1).reduce((s, e) => s + e.fuelLiters, 0);
      if (dist > 0 && litersBetween > 0) avgKmPerL = dist / litersBetween;
    }

    return { total, fuelTotal, totalLiters, avgKmPerL };
  }, [expenses]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const litersVal = parseDec(fuelLiters);
    const priceVal = parseDec(fuelPrice);
    let amountVal = parseDec(amount);

    if (amountVal <= 0 && category === 'combustivel' && litersVal > 0 && priceVal > 0) {
      amountVal = Math.round(litersVal * priceVal * 100) / 100;
    }

    if (amountVal <= 0) {
      setError('Informe um valor válido maior que zero.');
      return;
    }

    setError(null);
    setSaving(true);
    try {
      await onAddExpense({
        date,
        category,
        amount: amountVal,
        description,
        fuelLiters: category === 'combustivel' ? litersVal : 0,
        fuelPricePerLiter: category === 'combustivel' ? priceVal : 0,
        fuelType: category === 'combustivel' ? fuelType : 'na',
        odometerKm: parseDec(odometerKm),
      });
      setAmount('');
      setDescription('');
      setFuelLiters('');
      setFuelPrice('');
      setOdometerKm('');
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
            Despesas e combustível
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-400 mt-0.5">
            Alimente seus gastos para manter o custo real por km no copiloto sempre atualizado.
          </p>
        </div>

        <button
          type="button"
          onClick={() => setShowForm((v) => !v)}
          className="min-h-[44px] px-5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors cursor-pointer whitespace-nowrap self-start sm:self-auto"
        >
          {showForm ? <X className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
          {showForm ? 'Fechar formulário' : 'Nova despesa'}
        </button>
      </div>

      {/* Summary Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Total acumulado</p>
          <p className="font-mono-num text-2xl font-bold text-slate-900 dark:text-white mt-1.5">
            {formatCurrency(summary.total)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            {expenses.length} lançamentos
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Combustível</p>
          <p className="font-mono-num text-2xl font-bold text-slate-900 dark:text-white mt-1.5">
            {formatCurrency(summary.fuelTotal)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            <span className="font-mono-num">{formatNumber(summary.totalLiters, 1)} L</span>
            {summary.avgKmPerL > 0 ? ` · média ${formatNumber(summary.avgKmPerL, 1)} km/L` : ''}
          </p>
        </div>

        <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5">
          <p className="text-xs text-slate-500 dark:text-slate-400">Custo/km no copiloto</p>
          <p className="font-mono-num text-2xl font-bold text-emerald-600 dark:text-emerald-400 mt-1.5">
            {formatCurrency(effectiveCostPerKm)}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            {isAutoCostActive ? 'Calculado pelos seus gastos reais' : 'Usando valor manual configurado'}
          </p>
        </div>
      </div>

      {/* Add Form */}
      {showForm && (
        <form
          onSubmit={handleSubmit}
          className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl p-5 space-y-4"
        >
          <h2 className="font-display text-sm font-bold text-slate-900 dark:text-white">Lançar despesa</h2>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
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
              <span className="text-xs text-slate-600 dark:text-slate-400">Categoria</span>
              <select
                value={category}
                onChange={(e) => setCategory(e.target.value as ExpenseCategory)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              >
                {CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {EXPENSE_CATEGORY_LABELS[c]}
                  </option>
                ))}
              </select>
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Valor (R$)</span>
              <input
                type="text"
                inputMode="decimal"
                placeholder="180,00"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
              />
            </label>
            <label className="block">
              <span className="text-xs text-slate-600 dark:text-slate-400">Descrição</span>
              <input
                type="text"
                maxLength={160}
                placeholder="Ex: Posto Shell Av. Brasil"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
              />
            </label>
          </div>

          {category === 'combustivel' && (
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 pt-1">
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Tipo</span>
                <select
                  value={fuelType}
                  onChange={(e) => setFuelType(e.target.value as ExpenseFuelType)}
                  className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] text-sm text-slate-900 dark:text-white"
                >
                  <option value="gasolina">Gasolina</option>
                  <option value="etanol">Etanol</option>
                  <option value="gnv">GNV</option>
                  <option value="diesel">Diesel</option>
                  <option value="eletrico">Elétrico (kWh)</option>
                </select>
              </label>
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Litros / m³</span>
                <input
                  type="text"
                  inputMode="decimal"
                  placeholder="32,5"
                  value={fuelLiters}
                  onChange={(e) => setFuelLiters(e.target.value)}
                  className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
                />
              </label>
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Preço / litro</span>
                <input
                  type="text"
                  inputMode="decimal"
                  placeholder="5,79"
                  value={fuelPrice}
                  onChange={(e) => setFuelPrice(e.target.value)}
                  className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
                />
              </label>
              <label className="block">
                <span className="text-xs text-slate-600 dark:text-slate-400">Odômetro (km)</span>
                <input
                  type="text"
                  inputMode="numeric"
                  placeholder="54200"
                  value={odometerKm}
                  onChange={(e) => setOdometerKm(e.target.value)}
                  className="mt-1 w-full min-h-[42px] px-3 rounded-xl border border-slate-200 dark:border-[#232E3E] bg-slate-50 dark:bg-[#0B0F14] font-mono-num text-sm text-slate-900 dark:text-white"
                />
              </label>
            </div>
          )}

          {error && <p className="text-xs text-red-600 dark:text-red-400">{error}</p>}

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
              {saving ? 'Salvando...' : 'Salvar despesa'}
            </button>
          </div>
        </form>
      )}

      {/* Filter Bar */}
      <div className="flex flex-wrap gap-1.5">
        <button
          type="button"
          onClick={() => setCatFilter('all')}
          className={`min-h-[36px] px-3.5 rounded-lg text-xs font-semibold border transition-colors cursor-pointer ${
            catFilter === 'all'
              ? 'border-emerald-500 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
              : 'border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-slate-600 dark:text-slate-400'
          }`}
        >
          Todas
        </button>
        {CATEGORIES.map((c) => (
          <button
            key={c}
            type="button"
            onClick={() => setCatFilter(c)}
            className={`min-h-[36px] px-3 rounded-lg text-xs font-semibold border transition-colors cursor-pointer whitespace-nowrap ${
              catFilter === c
                ? 'border-emerald-500 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                : 'border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-slate-600 dark:text-slate-400'
            }`}
          >
            {EXPENSE_CATEGORY_LABELS[c]}
          </button>
        ))}
      </div>

      {/* Expense List */}
      <div className="border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] rounded-2xl overflow-hidden">
        {filtered.length === 0 ? (
          <div className="p-10 text-center">
            <p className="text-sm font-medium text-slate-700 dark:text-slate-300">
              Nenhuma despesa registrada nesta categoria.
            </p>
          </div>
        ) : (
          <div className="divide-y divide-slate-100 dark:divide-[#1F2937]">
            {filtered.map((exp) => (
              <div
                key={exp.id}
                className="px-5 py-3.5 flex items-center justify-between gap-4 hover:bg-slate-50 dark:hover:bg-[#18202B] transition-colors"
              >
                <div className="min-w-0">
                  <div className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                    {exp.description || EXPENSE_CATEGORY_LABELS[exp.category]}
                  </div>
                  <div className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                    {EXPENSE_CATEGORY_LABELS[exp.category]} · {formatDateBR(exp.date)}
                    {exp.fuelLiters > 0 ? ` · ${formatNumber(exp.fuelLiters, 1)} L` : ''}
                    {exp.odometerKm > 0 ? ` · ${formatNumber(exp.odometerKm, 0)} km` : ''}
                  </div>
                </div>
                <div className="flex items-center gap-3 shrink-0">
                  <span className="font-mono-num text-sm font-bold text-slate-900 dark:text-white">
                    {formatCurrency(exp.amount)}
                  </span>
                  <button
                    type="button"
                    onClick={() => void onDeleteExpense(exp.id)}
                    className="w-9 h-9 rounded-lg hover:bg-red-500/10 text-slate-400 hover:text-red-500 inline-flex items-center justify-center cursor-pointer"
                    aria-label="Excluir despesa"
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
