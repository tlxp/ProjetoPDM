// Contrato partilhado com o Backend (POST /rotas). Manter sincronizado com backend/src/types/route.ts.

export type TransportMode = "WALK" | "BUS" | "METRO" | "TRAIN";

export type SortCriterion = "PRICE" | "DURATION" | "ARRIVAL";

export interface Coordinates {
  lat: number;
  lng: number;
}

export interface RouteLeg {
  mode: TransportMode;
  line?: string;
  fromStop: string;
  toStop: string;
  departureTime: string;
  arrivalTime: string;
  path: Coordinates[];
}

export interface RouteOption {
  id: string;
  priceEuros: number;
  durationMinutes: number;
  arrivalTime: string;
  transfers: number;
  legs: RouteLeg[];
}

export interface SearchRoutesRequest {
  origin: Coordinates;
  destination: Coordinates;
  departureTime?: string;
  sortBy: SortCriterion;
}

export interface SearchRoutesResponse {
  options: RouteOption[];
}
