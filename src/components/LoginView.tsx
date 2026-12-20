import { useState } from 'react';
import { Gauge, ShieldCheck, Volume2, Camera, Navigation, Sun, Moon } from 'lucide-react';

interface LoginViewProps {
  onSignIn: () => Promise<void>;
  error: string | null;
  darkMode: boolean;
  onToggleTheme: () => void;
}

const HERO_IMAGE = '/src/assets/images/cockpit_night_city_1797727634878.jpg';

export function LoginView({ onSignIn, error, darkMode, onToggleTheme }: LoginViewProps) {
  const [submitting, setSubmitting] = useState(false);
  const [imgFailed, setImgFailed] = useState(false);

  const handleClick = async () => {
    setSubmitting(true);
    try {
      await onSignIn();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-[#0B0F14] text-slate-900 dark:text-slate-100 flex flex-col lg:flex-row">
      {/* Left: Action & Value Proposition */}
      <div className="flex-1 flex flex-col justify-between p-6 sm:p-10 lg:p-14 xl:p-20">
        <div className="flex items-center justify-between gap-4">
          <span className="font-display text-xl font-extrabold tracking-tight text-slate-900 dark:text-white whitespace-nowrap shrink-0">
            RotaLucro
          </span>
          <button
            type="button"
            onClick={onToggleTheme}
            className="min-h-[40px] px-3 rounded-lg border border-slate-200 dark:border-[#232E3E] bg-white dark:bg-[#131A23] text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-[#1C2532] inline-flex items-center gap-2 text-xs font-medium transition-colors cursor-pointer whitespace-nowrap shrink-0"
            aria-label={darkMode ? 'Ativar tema claro' : 'Ativar tema escuro'}
          >
            {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            {darkMode ? 'Modo dia' : 'Modo noite'}
          </button>
        </div>

        <div className="max-w-xl my-12 lg:my-0">
          <p className="text-xs font-semibold tracking-wider text-emerald-600 dark:text-emerald-400 mb-4">
            Gestão financeira · Copiloto de corridas · Quilometragem
          </p>
          <h1
            className="font-display font-extrabold text-slate-900 dark:text-white tracking-tight leading-[1.08] mb-5"
            style={{ fontSize: 'clamp(2.15rem, 3.8vw, 3.4rem)', textWrap: 'balance' }}
          >
            Saiba quanto você lucra antes mesmo de aceitar a corrida.
          </h1>
          <p className="text-[15px] leading-relaxed text-slate-600 dark:text-slate-400 mb-8 max-w-lg">
            Controle faturamento, combustível, manutenção e odômetro em um só lugar. Use o semáforo de valores com leitura de captura de tela, alerta por voz e atalho direto para o mapa.
          </p>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-8 gap-y-5 border-t border-slate-200 dark:border-[#232E3E] pt-7 mb-9">
            <div className="flex items-start gap-3">
              <Gauge className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
              <div>
                <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Semáforo de valores</h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                  Classificação verde, amarela ou vermelha com base nas suas metas de R$/km e R$/h.
                </p>
              </div>
            </div>
            <div className="flex items-start gap-3">
              <Camera className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
              <div>
                <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Leitura de captura</h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                  Envie ou cole o print da oferta para calcular o lucro líquido real em segundos.
                </p>
              </div>
            </div>
            <div className="flex items-start gap-3">
              <Volume2 className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
              <div>
                <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Alerta por voz e áudio</h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                  Aviso falado em português e bipes distintos para você manter os olhos na via.
                </p>
              </div>
            </div>
            <div className="flex items-start gap-3">
              <Navigation className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
              <div>
                <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Atalho para o mapa</h2>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5 leading-relaxed">
                  Abra a rota ou postos próximos direto no Google Maps ou Waze com um toque.
                </p>
              </div>
            </div>
          </div>

          {error && (
            <div className="mb-4 px-4 py-3 rounded-xl border border-red-500/30 bg-red-500/10 text-red-700 dark:text-red-300 text-sm">
              {error}
            </div>
          )}

          <button
            type="button"
            onClick={handleClick}
            disabled={submitting}
            className="w-full sm:w-auto min-h-[48px] px-7 py-3 rounded-xl bg-emerald-600 hover:bg-emerald-500 active:scale-[0.99] text-white font-semibold text-sm inline-flex items-center justify-center gap-3 transition-all cursor-pointer disabled:opacity-60"
          >
            <svg className="w-4 h-4 shrink-0" viewBox="0 0 24 24" aria-hidden="true">
              <path
                fill="currentColor"
                d="M21.35 11.1h-9.18v2.73h5.51c-.24 1.48-1.66 4.35-5.51 4.35-3.32 0-6.03-2.75-6.03-6.18s2.71-6.18 6.03-6.18c1.89 0 3.16.81 3.88 1.5l2.64-2.55C17 3.2 14.82 2.25 12.17 2.25 6.83 2.25 2.5 6.58 2.5 12s4.33 9.75 9.67 9.75c5.58 0 9.28-3.92 9.28-9.45 0-.64-.07-1.12-.1-1.2z"
              />
            </svg>
            {submitting ? 'Conectando...' : 'Entrar com conta Google'}
          </button>

          <p className="mt-4 text-xs text-slate-500 dark:text-slate-400 flex items-center gap-1.5">
            <ShieldCheck className="w-3.5 h-3.5 shrink-0" />
            Seus registros financeiros ficam privados e sincronizados na sua conta.
          </p>
        </div>

        <div className="text-xs text-slate-500 dark:text-slate-500">
          RotaLucro · Para motoristas de Uber, 99 e inDrive
        </div>
      </div>

      {/* Right: Editorial Photography */}
      <div className="relative hidden lg:block lg:w-[46%] xl:w-[48%] min-h-[540px] bg-slate-900 overflow-hidden">
        {!imgFailed ? (
          <img
            src={HERO_IMAGE}
            alt="Interior de carro de motorista de aplicativo em avenida urbana ao anoitecer"
            referrerPolicy="no-referrer"
            onError={() => setImgFailed(true)}
            className="w-full h-full object-cover"
          />
        ) : (
          <div className="w-full h-full bg-gradient-to-br from-slate-900 via-[#101c24] to-emerald-950" />
        )}
        <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/25 to-black/15" />
        <div className="absolute bottom-10 left-10 right-10 text-white">
          <div className="border-2 border-amber-400/70 bg-[#101815]/92 backdrop-blur-md rounded-2xl p-5 max-w-md shadow-xl">
            <div className="grid grid-cols-4 gap-3">
              <div>
                <div className="text-[11px] text-slate-300 mb-1">R$/Km</div>
                <div className="flex items-center gap-1.5">
                  <span className="w-[4px] h-6 rounded-full bg-amber-400 shrink-0" aria-hidden="true" />
                  <span className="font-mono-num text-lg font-extrabold">1,65</span>
                </div>
              </div>
              <div>
                <div className="text-[11px] text-slate-300 mb-1">R$/Hora</div>
                <div className="flex items-center gap-1.5">
                  <span className="w-[4px] h-6 rounded-full bg-amber-400 shrink-0" aria-hidden="true" />
                  <span className="font-mono-num text-lg font-extrabold">43,88</span>
                </div>
              </div>
              <div>
                <div className="text-[11px] text-slate-300 mb-1">Nota</div>
                <div className="flex items-center gap-1.5">
                  <span className="w-[4px] h-6 rounded-full bg-emerald-500 shrink-0" aria-hidden="true" />
                  <span className="font-mono-num text-lg font-extrabold">5,00</span>
                </div>
              </div>
              <div>
                <div className="text-[11px] text-slate-300 mb-1">R$/Min</div>
                <div className="flex items-center gap-1.5">
                  <span className="w-[4px] h-6 rounded-full bg-amber-400 shrink-0" aria-hidden="true" />
                  <span className="font-mono-num text-lg font-extrabold">0,73</span>
                </div>
              </div>
            </div>
            <div className="mt-3 pt-2.5 border-t border-white/15 flex items-center justify-between text-xs">
              <div className="flex items-center gap-2">
                <span className="px-1.5 py-0.5 rounded bg-amber-400 text-slate-950 font-extrabold text-[10px]">
                  99
                </span>
                <span className="font-mono-num font-bold">0h32m • 14,2km</span>
              </div>
              <span className="font-mono-num text-emerald-300 font-semibold">Dinheiro · 1,1x</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
