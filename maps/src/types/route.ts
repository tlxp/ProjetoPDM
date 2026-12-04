// Subconjunto do contrato partilhado com mobile/backend (mobile/src/types/route.ts).

export type TransportMode = "WALK" | "BUS" | "METRO" | "TRAIN";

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
