import type { MapApp } from '../types/models';

export function buildMapSearchUrl(queryText: string, app: MapApp = 'google_maps'): string {
  const clean = queryText.trim();
  const encoded = encodeURIComponent(clean || 'Posto de combustível');
  if (app === 'waze') {
    return `https://waze.com/ul?q=${encoded}&navigate=yes`;
  }
  return `https://www.google.com/maps/search/?api=1&query=${encoded}`;
}

export function buildMapRouteUrl(origin: string, destination: string, app: MapApp = 'google_maps'): string {
  const cleanDest = destination.trim();
  const cleanOrig = origin.trim();
  if (app === 'waze') {
    return `https://waze.com/ul?q=${encodeURIComponent(cleanDest || cleanOrig)}&navigate=yes`;
  }
  if (cleanOrig && cleanDest) {
    return `https://www.google.com/maps/dir/?api=1&origin=${encodeURIComponent(cleanOrig)}&destination=${encodeURIComponent(cleanDest)}&travelmode=driving`;
  }
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(cleanDest || cleanOrig)}`;
}

export const QUICK_MAP_SHORTCUTS = [
  { id: 'gas', label: 'Posto próximo', query: 'posto de combustivel mais proximo' },
  { id: 'airport', label: 'Aeroporto', query: 'aeroporto mais proximo' },
  { id: 'wash', label: 'Lava-jato', query: 'lava jato mais proximo' },
  { id: 'rest', label: 'Banheiro / Café', query: 'padaria estacionamento perto de mim' },
] as const;
