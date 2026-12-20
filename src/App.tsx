/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { useCallback, useEffect, useMemo, useState } from 'react';
import { onAuthStateChanged, signInWithPopup, signOut, type User } from 'firebase/auth';
import {
  BarChart3,
  Car,
  LogOut,
  Moon,
  Radar,
  Receipt,
  Route,
  Settings,
  Sun,
  X,
} from 'lucide-react';
import type {
  ActiveTab,
  DriverProfile,
  ExpenseRecord,
  PeriodFilter,
  RideRecord,
  RideStatus,
  ShiftRecord,
} from './types/models';
import {
  auth,
  formatFriendlyFirestoreError,
  googleProvider,
  testConnection,
} from './lib/firebase';
import {
  createExpenseRecord,
  createRideRecord,
  createShiftRecord,
  defaultDriverProfile,
  deleteExpenseRecord,
  deleteRideRecord,
  deleteShiftRecord,
  ensureDriverProfile,
  fetchAllDriverData,
  updateDriverProfile,
  updateRideStatus,
} from './lib/db';
import { computeEffectiveCostPerKm } from './lib/calculations';
import { ErrorBoundary } from './components/ErrorBoundary';
import { LoginView } from './components/LoginView';
import { OverviewView } from './components/OverviewView';
import { CopilotView } from './components/CopilotView';
import { RidesView } from './components/RidesView';
import { ExpensesView } from './components/ExpensesView';
import { ShiftsView } from './components/ShiftsView';
import { SettingsView } from './components/SettingsView';

const THEME_STORAGE_KEY = 'rotalucro_theme_v1';

const NAV_ITEMS: { id: ActiveTab; label: string; shortLabel: string; icon: typeof BarChart3 }[] = [
  { id: 'overview', label: 'Visão geral', shortLabel: 'Resumo', icon: BarChart3 },
  { id: 'copilot', label: 'Modo copiloto', shortLabel: 'Copiloto', icon: Radar },
  { id: 'rides', label: 'Corridas', shortLabel: 'Corridas', icon: Car },
  { id: 'expenses', label: 'Despesas', shortLabel: 'Gastos', icon: Receipt },
  { id: 'shifts', label: 'Quilometragem', shortLabel: 'Turnos', icon: Route },
  { id: 'settings', label: 'Metas e áudio', shortLabel: 'Metas', icon: Settings },
];

const MOBILE_TABS = NAV_ITEMS.slice(0, 5);

function AppContent() {
  const [darkMode, setDarkMode] = useState<boolean>(() => {
    try {
      const saved = localStorage.getItem(THEME_STORAGE_KEY);
      if (saved === 'light') return false;
      if (saved === 'dark') return true;
      return true;
    } catch {
      return true;
    }
  });

  const [authReady, setAuthReady] = useState(false);
  const [user, setUser] = useState<User | null>(null);
  const [authError, setAuthError] = useState<string | null>(null);

  const [loadingData, setLoadingData] = useState(false);
  const [dataError, setDataError] = useState<string | null>(null);

  const [activeTab, setActiveTab] = useState<ActiveTab>('overview');
  const [period, setPeriod] = useState<PeriodFilter>('30d');

  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [rides, setRides] = useState<RideRecord[]>([]);
  const [expenses, setExpenses] = useState<ExpenseRecord[]>([]);
  const [shifts, setShifts] = useState<ShiftRecord[]>([]);

  // Apply Tailwind v4 `.dark` class cleanly to <html>
  useEffect(() => {
    const root = document.documentElement;
    if (darkMode) {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
    try {
      localStorage.setItem(THEME_STORAGE_KEY, darkMode ? 'dark' : 'light');
    } catch {
      // Ignore storage failures
    }
  }, [darkMode]);

  // Run connection test once on startup and observe Firebase Auth state
  useEffect(() => {
    void testConnection();
    const unsub = onAuthStateChanged(auth, (u) => {
      setUser(u);
      setAuthReady(true);
    });
    return unsub;
  }, []);

  // Load driver profile and records once authenticated
  useEffect(() => {
    if (!authReady) return;
    if (!user) {
      setProfile(null);
      setRides([]);
      setExpenses([]);
      setShifts([]);
      setLoadingData(false);
      return;
    }

    let cancelled = false;
    setLoadingData(true);
    setDataError(null);

    (async () => {
      try {
        const driverProf = await ensureDriverProfile(user.uid, user.displayName || 'Motorista');
        const all = await fetchAllDriverData(user.uid);
        if (!cancelled) {
          setProfile(driverProf);
          setRides(all.rides);
          setExpenses(all.expenses);
          setShifts(all.shifts);
        }
      } catch (err) {
        if (!cancelled) {
          setProfile(defaultDriverProfile(user.uid, user.displayName || 'Motorista'));
          setDataError(formatFriendlyFirestoreError(err));
        }
      } finally {
        if (!cancelled) setLoadingData(false);
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [authReady, user]);

  const handleSignIn = useCallback(async () => {
    setAuthError(null);
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err) {
      const msg = err instanceof Error ? err.message : '';
      if (msg.includes('popup-closed-by-user')) {
        setAuthError('O login foi cancelado. Tente novamente quando quiser.');
      } else {
        setAuthError('Não foi possível entrar com sua conta Google agora.');
      }
    }
  }, []);

  const handleSignOut = useCallback(async () => {
    await signOut(auth);
  }, []);

  const costInfo = useMemo(() => {
    if (!profile) return { value: 0.78, isAutoActive: false, totalKmUsed: 0 };
    return computeEffectiveCostPerKm(profile, expenses, shifts, rides);
  }, [profile, expenses, shifts, rides]);

  const handleAddRide = useCallback(
    async (
      payload: Omit<RideRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>,
      customId?: string,
    ) => {
      if (!user) return;
      setDataError(null);
      try {
        const created = await createRideRecord(user.uid, payload, customId);
        setRides((prev) => [created, ...prev].sort((a, b) => b.date.localeCompare(a.date)));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
        throw err;
      }
    },
    [user],
  );

  const handleUpdateRideStatus = useCallback(
    async (ride: RideRecord, status: RideStatus) => {
      if (!user) return;
      setDataError(null);
      try {
        await updateRideStatus(user.uid, ride, status);
        setRides((prev) => prev.map((r) => (r.id === ride.id ? { ...r, status } : r)));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
      }
    },
    [user],
  );

  const handleDeleteRide = useCallback(
    async (rideId: string) => {
      if (!user) return;
      setDataError(null);
      try {
        await deleteRideRecord(user.uid, rideId);
        setRides((prev) => prev.filter((r) => r.id !== rideId));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
      }
    },
    [user],
  );

  const handleAddExpense = useCallback(
    async (payload: Omit<ExpenseRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>) => {
      if (!user) return;
      setDataError(null);
      try {
        const created = await createExpenseRecord(user.uid, payload);
        setExpenses((prev) => [created, ...prev].sort((a, b) => b.date.localeCompare(a.date)));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
        throw err;
      }
    },
    [user],
  );

  const handleDeleteExpense = useCallback(
    async (expId: string) => {
      if (!user) return;
      setDataError(null);
      try {
        await deleteExpenseRecord(user.uid, expId);
        setExpenses((prev) => prev.filter((e) => e.id !== expId));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
      }
    },
    [user],
  );

  const handleAddShift = useCallback(
    async (payload: Omit<ShiftRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>) => {
      if (!user) return;
      setDataError(null);
      try {
        const created = await createShiftRecord(user.uid, payload);
        setShifts((prev) => [created, ...prev].sort((a, b) => b.date.localeCompare(a.date)));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
        throw err;
      }
    },
    [user],
  );

  const handleDeleteShift = useCallback(
    async (shiftId: string) => {
      if (!user) return;
      setDataError(null);
      try {
        await deleteShiftRecord(user.uid, shiftId);
        setShifts((prev) => prev.filter((s) => s.id !== shiftId));
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
      }
    },
    [user],
  );

  const handleSaveProfile = useCallback(
    async (updates: Omit<DriverProfile, 'ownerId' | 'createdAt' | 'updatedAt'>) => {
      if (!user) return;
      setDataError(null);
      try {
        const updated = await updateDriverProfile(user.uid, updates);
        setProfile(updated);
      } catch (err) {
        setDataError(formatFriendlyFirestoreError(err));
      }
    },
    [user],
  );

  const handleToggleVoice = useCallback(async () => {
    if (!profile) return;
    await handleSaveProfile({
      displayName: profile.displayName,
      vehicleLabel: profile.vehicleLabel,
      fuelType: profile.fuelType,
      costPerKmMode: profile.costPerKmMode,
      manualCostPerKm: profile.manualCostPerKm,
      greenMinPerKm: profile.greenMinPerKm,
      greenMinPerHour: profile.greenMinPerHour,
      yellowMinPerKm: profile.yellowMinPerKm,
      yellowMinPerHour: profile.yellowMinPerHour,
      minFare: profile.minFare,
      minRating: profile.minRating,
      dailyGoal: profile.dailyGoal,
      monthlyGoal: profile.monthlyGoal,
      voiceEnabled: !profile.voiceEnabled,
      chimeEnabled: profile.chimeEnabled,
      voiceRate: profile.voiceRate,
      preferredMapApp: profile.preferredMapApp,
    });
  }, [profile, handleSaveProfile]);

  if (!authReady) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-50 dark:bg-[#0B0F14] text-slate-500 dark:text-slate-400 text-sm">
        Carregando RotaLucro...
      </div>
    );
  }

  if (!user) {
    return (
      <LoginView
        onSignIn={handleSignIn}
        error={authError}
        darkMode={darkMode}
        onToggleTheme={() => setDarkMode((v) => !v)}
      />
    );
  }

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-[#0B0F14] text-slate-900 dark:text-slate-100 flex">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex lg:flex-col lg:w-60 lg:fixed lg:inset-y-0 border-r border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#0F151D] p-5">
        <div className="mb-8 px-2">
          <span className="font-display text-xl font-extrabold tracking-tight text-slate-900 dark:text-white">
            RotaLucro
          </span>
        </div>

        <nav className="flex-1 space-y-1" aria-label="Navegação principal">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveTab(item.id)}
                className={`w-full min-h-[44px] px-3.5 rounded-xl text-sm font-medium flex items-center gap-3 transition-colors cursor-pointer whitespace-nowrap ${
                  active
                    ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-[#17202C] hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                <Icon className="w-[18px] h-[18px] shrink-0" />
                {item.label}
              </button>
            );
          })}
        </nav>

        <div className="border-t border-slate-200 dark:border-[#232E3E] pt-4 space-y-1">
          <button
            type="button"
            onClick={() => setDarkMode((v) => !v)}
            className="w-full min-h-[40px] px-3 rounded-xl text-xs font-medium text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-[#17202C] flex items-center gap-2.5 cursor-pointer transition-colors"
          >
            {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            {darkMode ? 'Alternar para modo dia' : 'Alternar para modo noite'}
          </button>
          <button
            type="button"
            onClick={() => void handleSignOut()}
            className="w-full min-h-[40px] px-3 rounded-xl text-xs font-medium text-slate-600 dark:text-slate-400 hover:bg-red-500/10 hover:text-red-600 dark:hover:text-red-400 flex items-center gap-2.5 cursor-pointer transition-colors"
          >
            <LogOut className="w-4 h-4" />
            Sair da conta
          </button>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 lg:pl-60 flex flex-col min-w-0">
        {/* Compact Mobile Header (52px) */}
        <header className="lg:hidden sticky top-0 z-30 h-[52px] px-4 border-b border-slate-200 dark:border-[#232E3E] bg-white/90 dark:bg-[#0F151D]/90 backdrop-blur-md flex items-center justify-between gap-4">
          <span className="font-display text-lg font-extrabold tracking-tight text-slate-900 dark:text-white whitespace-nowrap shrink-0">
            RotaLucro
          </span>
          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              onClick={() => setDarkMode((v) => !v)}
              className="w-10 h-10 rounded-xl flex items-center justify-center text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-[#1C2532] cursor-pointer"
              aria-label={darkMode ? 'Ativar modo dia' : 'Ativar modo noite'}
            >
              {darkMode ? <Sun className="w-[18px] h-[18px]" /> : <Moon className="w-[18px] h-[18px]" />}
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('settings')}
              className={`w-10 h-10 rounded-xl flex items-center justify-center cursor-pointer ${
                activeTab === 'settings'
                  ? 'text-emerald-600 dark:text-emerald-400 bg-emerald-500/10'
                  : 'text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-[#1C2532]'
              }`}
              aria-label="Metas e configurações"
            >
              <Settings className="w-[18px] h-[18px]" />
            </button>
            <button
              type="button"
              onClick={() => void handleSignOut()}
              className="w-10 h-10 rounded-xl flex items-center justify-center text-slate-600 dark:text-slate-300 hover:text-red-500 cursor-pointer"
              aria-label="Sair"
            >
              <LogOut className="w-[18px] h-[18px]" />
            </button>
          </div>
        </header>

        <main className="flex-1 w-full max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-6 pb-24 lg:pb-10">
          {dataError && (
            <div className="mb-5 px-4 py-3 rounded-xl border border-red-500/30 bg-red-500/10 text-red-700 dark:text-red-300 text-sm flex items-center justify-between gap-4">
              <span>{dataError}</span>
              <button
                type="button"
                onClick={() => setDataError(null)}
                className="shrink-0 p-1 rounded-lg hover:bg-red-500/10 cursor-pointer"
                aria-label="Fechar aviso"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          )}

          {loadingData || !profile ? (
            <div className="space-y-4">
              <div className="h-8 w-56 rounded-xl bg-slate-200 dark:bg-[#131A23] animate-pulse" />
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
                {[1, 2, 3, 4].map((i) => (
                  <div key={i} className="h-28 rounded-2xl bg-slate-200 dark:bg-[#131A23] animate-pulse" />
                ))}
              </div>
              <div className="h-64 rounded-2xl bg-slate-200 dark:bg-[#131A23] animate-pulse" />
            </div>
          ) : (
            <>
              {activeTab === 'overview' && (
                <OverviewView
                  profile={profile}
                  rides={rides}
                  expenses={expenses}
                  shifts={shifts}
                  period={period}
                  onChangePeriod={setPeriod}
                  effectiveCostPerKm={costInfo.value}
                  isAutoCostActive={costInfo.isAutoActive}
                  darkMode={darkMode}
                  onNavigate={setActiveTab}
                />
              )}

              {activeTab === 'copilot' && (
                <CopilotView
                  profile={profile}
                  effectiveCostPerKm={costInfo.value}
                  isAutoCostActive={costInfo.isAutoActive}
                  onSaveRide={handleAddRide}
                  onToggleVoice={handleToggleVoice}
                />
              )}

              {activeTab === 'rides' && (
                <RidesView
                  profile={profile}
                  rides={rides}
                  effectiveCostPerKm={costInfo.value}
                  onAddRide={handleAddRide}
                  onUpdateStatus={handleUpdateRideStatus}
                  onDeleteRide={handleDeleteRide}
                />
              )}

              {activeTab === 'expenses' && (
                <ExpensesView
                  expenses={expenses}
                  effectiveCostPerKm={costInfo.value}
                  isAutoCostActive={costInfo.isAutoActive}
                  onAddExpense={handleAddExpense}
                  onDeleteExpense={handleDeleteExpense}
                />
              )}

              {activeTab === 'shifts' && (
                <ShiftsView
                  shifts={shifts}
                  rides={rides}
                  onAddShift={handleAddShift}
                  onDeleteShift={handleDeleteShift}
                />
              )}

              {activeTab === 'settings' && (
                <SettingsView
                  profile={profile}
                  rides={rides}
                  expenses={expenses}
                  shifts={shifts}
                  effectiveCostPerKm={costInfo.value}
                  onSaveProfile={handleSaveProfile}
                />
              )}
            </>
          )}
        </main>

        {/* Mobile Bottom Tab Bar (64px) */}
        <nav
          className="lg:hidden fixed bottom-0 left-0 right-0 z-40 h-16 pb-safe border-t border-slate-200 dark:border-[#232E3E] bg-white/95 dark:bg-[#0F151D]/95 backdrop-blur-md grid grid-cols-5"
          aria-label="Navegação inferior"
        >
          {MOBILE_TABS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveTab(item.id)}
                className={`flex flex-col items-center justify-center gap-0.5 text-[10px] font-medium transition-colors cursor-pointer ${
                  active
                    ? 'text-emerald-600 dark:text-emerald-400 font-semibold'
                    : 'text-slate-500 dark:text-slate-400'
                }`}
              >
                <Icon className="w-5 h-5" />
                <span>{item.shortLabel}</span>
              </button>
            );
          })}
        </nav>
      </div>
    </div>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <AppContent />
    </ErrorBoundary>
  );
}
