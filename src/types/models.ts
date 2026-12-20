import type { Timestamp } from 'firebase/firestore';

export type RidePlatform = 'uber' | '99' | 'indrive' | 'particular' | 'outro';
export type ShiftPlatform = 'uber' | '99' | 'indrive' | 'misto';
export type FuelType = 'gasolina' | 'etanol' | 'gnv' | 'diesel' | 'eletrico' | 'hibrido';
export type ExpenseFuelType = 'gasolina' | 'etanol' | 'gnv' | 'diesel' | 'eletrico' | 'na';
export type ExpenseCategory =
  | 'combustivel'
  | 'manutencao'
  | 'aluguel'
  | 'seguro'
  | 'lavagem'
  | 'pedagio'
  | 'alimentacao'
  | 'internet'
  | 'outros';
export type SemaphoreRating = 'green' | 'yellow' | 'red';
export type RideStatus = 'accepted' | 'rejected' | 'completed';
export type RideSource = 'manual' | 'copilot' | 'screenshot';
export type CostPerKmMode = 'manual' | 'auto';
export type MapApp = 'google_maps' | 'waze';
export type PeriodFilter = 'today' | '7d' | '30d' | 'all';
export type ActiveTab = 'overview' | 'copilot' | 'rides' | 'expenses' | 'shifts' | 'settings';

export interface DriverProfile {
  ownerId: string;
  displayName: string;
  vehicleLabel: string;
  fuelType: FuelType;
  costPerKmMode: CostPerKmMode;
  manualCostPerKm: number;
  greenMinPerKm: number;
  greenMinPerHour: number;
  yellowMinPerKm: number;
  yellowMinPerHour: number;
  minFare: number;
  minRating: number;
  dailyGoal: number;
  monthlyGoal: number;
  voiceEnabled: boolean;
  chimeEnabled: boolean;
  voiceRate: number;
  preferredMapApp: MapApp;
  createdAt?: Timestamp;
  updatedAt?: Timestamp;
}

export interface RideRecord {
  id: string;
  ownerId: string;
  platform: RidePlatform;
  date: string;
  fare: number;
  tip: number;
  tripDistanceKm: number;
  pickupDistanceKm: number;
  tripDurationMin: number;
  pickupDurationMin: number;
  costPerKmUsed: number;
  netProfit: number;
  pricePerKm: number;
  pricePerHour: number;
  rating: SemaphoreRating;
  status: RideStatus;
  origin: string;
  destination: string;
  passengerRating: number;
  notes: string;
  hasLocalScreenshot: boolean;
  source: RideSource;
  createdAt?: Timestamp;
  updatedAt?: Timestamp;
}

export interface ExpenseRecord {
  id: string;
  ownerId: string;
  date: string;
  category: ExpenseCategory;
  amount: number;
  description: string;
  fuelLiters: number;
  fuelPricePerLiter: number;
  fuelType: ExpenseFuelType;
  odometerKm: number;
  createdAt?: Timestamp;
  updatedAt?: Timestamp;
}

export interface ShiftRecord {
  id: string;
  ownerId: string;
  date: string;
  startKm: number;
  endKm: number;
  totalKm: number;
  durationMinutes: number;
  platform: ShiftPlatform;
  notes: string;
  createdAt?: Timestamp;
  updatedAt?: Timestamp;
}

export interface ExtraOfferMeta {
  paymentMethod?: string;
  surgeMultiplier?: number;
  bonusNote?: string;
  passengerRidesCount?: number;
}

export interface OfferEvaluation {
  totalDistanceKm: number;
  totalDurationMin: number;
  totalRevenue: number;
  estimatedCost: number;
  netProfit: number;
  pricePerKm: number;
  pricePerHour: number;
  pricePerMin: number;
  netPerKm: number;
  netPerHour: number;
  passengerRatingValue: number;
  rating: SemaphoreRating;
  metricRatings: {
    km: SemaphoreRating;
    hour: SemaphoreRating;
    rating: SemaphoreRating | 'neutral';
    min: SemaphoreRating;
  };
  verdictLabel: string;
  verdictDetail: string;
  checks: {
    kmPass: boolean;
    kmWarn: boolean;
    hourPass: boolean;
    hourWarn: boolean;
    farePass: boolean;
    ratingPass: boolean;
  };
}
