import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
} from 'firebase/firestore';
import type {
  CostPerKmMode,
  DriverProfile,
  ExpenseCategory,
  ExpenseFuelType,
  ExpenseRecord,
  FuelType,
  MapApp,
  RidePlatform,
  RideRecord,
  RideSource,
  RideStatus,
  SemaphoreRating,
  ShiftPlatform,
  ShiftRecord,
} from '../types/models';
import { db, handleFirestoreError, OperationType } from './firebase';

const VALID_ID = /^[a-zA-Z0-9_-]+$/;
const VALID_DATE = /^[0-9]{4}-[0-9]{2}-[0-9]{2}$/;
const FUEL_TYPES = new Set<FuelType>(['gasolina', 'etanol', 'gnv', 'diesel', 'eletrico', 'hibrido']);
const EXP_FUEL_TYPES = new Set<ExpenseFuelType>(['gasolina', 'etanol', 'gnv', 'diesel', 'eletrico', 'na']);
const RIDE_PLATFORMS = new Set<RidePlatform>(['uber', '99', 'indrive', 'particular', 'outro']);
const SHIFT_PLATFORMS = new Set<ShiftPlatform>(['uber', '99', 'indrive', 'misto']);
const EXP_CATEGORIES = new Set<ExpenseCategory>([
  'combustivel',
  'manutencao',
  'aluguel',
  'seguro',
  'lavagem',
  'pedagio',
  'alimentacao',
  'internet',
  'outros',
]);
const RATINGS = new Set<SemaphoreRating>(['green', 'yellow', 'red']);
const STATUSES = new Set<RideStatus>(['accepted', 'rejected', 'completed']);
const SOURCES = new Set<RideSource>(['manual', 'copilot', 'screenshot']);

function clampNum(val: number, min: number, max: number): number {
  const n = Number.isFinite(val) ? val : 0;
  return Math.max(min, Math.min(max, n));
}

function round2(val: number): number {
  return Math.round(val * 100) / 100;
}

function safeStr(val: string, maxLen: number): string {
  return String(val ?? '').trim().slice(0, maxLen);
}

function safeDate(val: string): string {
  if (VALID_DATE.test(val)) return val;
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

export function createId(prefix: string): string {
  const rand = Math.random().toString(36).slice(2, 10);
  const ts = Date.now().toString(36);
  const id = `${prefix}_${ts}_${rand}`;
  return VALID_ID.test(id) ? id : `${prefix}_${ts}`;
}

export function defaultDriverProfile(userId: string, displayName: string): DriverProfile {
  return {
    ownerId: userId,
    displayName: safeStr(displayName || 'Motorista', 80) || 'Motorista',
    vehicleLabel: '',
    fuelType: 'gasolina',
    costPerKmMode: 'auto',
    manualCostPerKm: 0.78,
    greenMinPerKm: 2.0,
    greenMinPerHour: 45,
    yellowMinPerKm: 1.5,
    yellowMinPerHour: 32,
    minFare: 8,
    minRating: 4.65,
    dailyGoal: 300,
    monthlyGoal: 6500,
    voiceEnabled: false,
    chimeEnabled: true,
    voiceRate: 1.05,
    preferredMapApp: 'google_maps',
  };
}

export async function ensureDriverProfile(userId: string, displayName: string): Promise<DriverProfile> {
  const path = `drivers/${userId}`;
  try {
    const ref = doc(db, 'drivers', userId);
    const snap = await getDoc(ref);
    if (snap.exists()) {
      return snap.data() as DriverProfile;
    }
    const profile = defaultDriverProfile(userId, displayName);
    await setDoc(ref, {
      ...profile,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return profile;
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, path);
  }
}

export async function updateDriverProfile(
  userId: string,
  updates: Omit<DriverProfile, 'ownerId' | 'createdAt' | 'updatedAt'>,
): Promise<DriverProfile> {
  const path = `drivers/${userId}`;
  try {
    const sanitized = {
      displayName: safeStr(updates.displayName, 80) || 'Motorista',
      vehicleLabel: safeStr(updates.vehicleLabel, 80),
      fuelType: FUEL_TYPES.has(updates.fuelType) ? updates.fuelType : 'gasolina',
      costPerKmMode: (updates.costPerKmMode === 'manual' ? 'manual' : 'auto') as CostPerKmMode,
      manualCostPerKm: round2(clampNum(updates.manualCostPerKm, 0, 20)),
      greenMinPerKm: round2(clampNum(updates.greenMinPerKm, 0.1, 50)),
      greenMinPerHour: round2(clampNum(updates.greenMinPerHour, 1, 500)),
      yellowMinPerKm: round2(clampNum(updates.yellowMinPerKm, 0.1, 50)),
      yellowMinPerHour: round2(clampNum(updates.yellowMinPerHour, 1, 500)),
      minFare: round2(clampNum(updates.minFare, 0, 500)),
      minRating: round2(clampNum(updates.minRating, 0, 5)),
      dailyGoal: round2(clampNum(updates.dailyGoal, 0, 10000)),
      monthlyGoal: round2(clampNum(updates.monthlyGoal, 0, 200000)),
      voiceEnabled: Boolean(updates.voiceEnabled),
      chimeEnabled: Boolean(updates.chimeEnabled),
      voiceRate: round2(clampNum(updates.voiceRate, 0.6, 1.6)),
      preferredMapApp: (updates.preferredMapApp === 'waze' ? 'waze' : 'google_maps') as MapApp,
      updatedAt: serverTimestamp(),
    };
    await updateDoc(doc(db, 'drivers', userId), sanitized);
    return { ownerId: userId, ...sanitized, updatedAt: undefined };
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, path);
  }
}

export async function fetchAllDriverData(userId: string): Promise<{
  rides: RideRecord[];
  expenses: ExpenseRecord[];
  shifts: ShiftRecord[];
}> {
  const ridesPath = `drivers/${userId}/rides`;
  const expensesPath = `drivers/${userId}/expenses`;
  const shiftsPath = `drivers/${userId}/shifts`;

  let rides: RideRecord[] = [];
  let expenses: ExpenseRecord[] = [];
  let shifts: ShiftRecord[] = [];

  try {
    const rq = query(
      collection(db, ridesPath),
      where('ownerId', '==', userId),
      orderBy('date', 'desc'),
      limit(200),
    );
    const snap = await getDocs(rq);
    rides = snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<RideRecord, 'id'>) }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, ridesPath);
  }

  try {
    const eq = query(
      collection(db, expensesPath),
      where('ownerId', '==', userId),
      orderBy('date', 'desc'),
      limit(200),
    );
    const snap = await getDocs(eq);
    expenses = snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<ExpenseRecord, 'id'>) }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, expensesPath);
  }

  try {
    const sq = query(
      collection(db, shiftsPath),
      where('ownerId', '==', userId),
      orderBy('date', 'desc'),
      limit(150),
    );
    const snap = await getDocs(sq);
    shifts = snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<ShiftRecord, 'id'>) }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, shiftsPath);
  }

  return { rides, expenses, shifts };
}

export async function createRideRecord(
  userId: string,
  payload: Omit<RideRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>,
  customId?: string,
): Promise<RideRecord> {
  const rideId = customId && VALID_ID.test(customId) ? customId : createId('ride');
  const path = `drivers/${userId}/rides/${rideId}`;
  try {
    const data = {
      ownerId: userId,
      platform: RIDE_PLATFORMS.has(payload.platform) ? payload.platform : 'uber',
      date: safeDate(payload.date),
      fare: round2(clampNum(payload.fare, 0.01, 10000)),
      tip: round2(clampNum(payload.tip, 0, 5000)),
      tripDistanceKm: round2(clampNum(payload.tripDistanceKm, 0.1, 1000)),
      pickupDistanceKm: round2(clampNum(payload.pickupDistanceKm, 0, 200)),
      tripDurationMin: Math.round(clampNum(payload.tripDurationMin, 1, 1440)),
      pickupDurationMin: Math.round(clampNum(payload.pickupDurationMin, 0, 180)),
      costPerKmUsed: round2(clampNum(payload.costPerKmUsed, 0, 20)),
      netProfit: round2(clampNum(payload.netProfit, -10000, 15000)),
      pricePerKm: round2(clampNum(payload.pricePerKm, 0, 1000)),
      pricePerHour: round2(clampNum(payload.pricePerHour, 0, 5000)),
      rating: RATINGS.has(payload.rating) ? payload.rating : 'yellow',
      status: STATUSES.has(payload.status) ? payload.status : 'completed',
      origin: safeStr(payload.origin, 120),
      destination: safeStr(payload.destination, 120),
      passengerRating: round2(clampNum(payload.passengerRating, 0, 5)),
      notes: safeStr(payload.notes, 300),
      hasLocalScreenshot: Boolean(payload.hasLocalScreenshot),
      source: SOURCES.has(payload.source) ? payload.source : 'manual',
    };

    await setDoc(doc(db, 'drivers', userId, 'rides', rideId), {
      ...data,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    return { id: rideId, ...data };
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function updateRideStatus(
  userId: string,
  ride: RideRecord,
  newStatus: RideStatus,
): Promise<void> {
  const path = `drivers/${userId}/rides/${ride.id}`;
  try {
    await updateDoc(doc(db, 'drivers', userId, 'rides', ride.id), {
      status: STATUSES.has(newStatus) ? newStatus : ride.status,
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, path);
  }
}

export async function deleteRideRecord(userId: string, rideId: string): Promise<void> {
  const path = `drivers/${userId}/rides/${rideId}`;
  try {
    await deleteDoc(doc(db, 'drivers', userId, 'rides', rideId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}

export async function createExpenseRecord(
  userId: string,
  payload: Omit<ExpenseRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>,
): Promise<ExpenseRecord> {
  const expId = createId('exp');
  const path = `drivers/${userId}/expenses/${expId}`;
  try {
    const data = {
      ownerId: userId,
      date: safeDate(payload.date),
      category: EXP_CATEGORIES.has(payload.category) ? payload.category : 'outros',
      amount: round2(clampNum(payload.amount, 0.01, 50000)),
      description: safeStr(payload.description, 160),
      fuelLiters: round2(clampNum(payload.fuelLiters, 0, 500)),
      fuelPricePerLiter: round2(clampNum(payload.fuelPricePerLiter, 0, 50)),
      fuelType: EXP_FUEL_TYPES.has(payload.fuelType) ? payload.fuelType : 'na',
      odometerKm: round2(clampNum(payload.odometerKm, 0, 2000000)),
    };

    await setDoc(doc(db, 'drivers', userId, 'expenses', expId), {
      ...data,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    return { id: expId, ...data };
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function deleteExpenseRecord(userId: string, expId: string): Promise<void> {
  const path = `drivers/${userId}/expenses/${expId}`;
  try {
    await deleteDoc(doc(db, 'drivers', userId, 'expenses', expId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}

export async function createShiftRecord(
  userId: string,
  payload: Omit<ShiftRecord, 'id' | 'ownerId' | 'createdAt' | 'updatedAt'>,
): Promise<ShiftRecord> {
  const shiftId = createId('shift');
  const path = `drivers/${userId}/shifts/${shiftId}`;
  try {
    const startKm = round2(clampNum(payload.startKm, 0, 2000000));
    const endKm = Math.max(startKm, round2(clampNum(payload.endKm, 0, 2000000)));
    const totalKm = round2(clampNum(endKm - startKm, 0, 5000));
    const data = {
      ownerId: userId,
      date: safeDate(payload.date),
      startKm,
      endKm,
      totalKm,
      durationMinutes: Math.round(clampNum(payload.durationMinutes, 1, 1440)),
      platform: SHIFT_PLATFORMS.has(payload.platform) ? payload.platform : 'misto',
      notes: safeStr(payload.notes, 240),
    };

    await setDoc(doc(db, 'drivers', userId, 'shifts', shiftId), {
      ...data,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    return { id: shiftId, ...data };
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function deleteShiftRecord(userId: string, shiftId: string): Promise<void> {
  const path = `drivers/${userId}/shifts/${shiftId}`;
  try {
    await deleteDoc(doc(db, 'drivers', userId, 'shifts', shiftId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}
