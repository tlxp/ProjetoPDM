import { RouteOption } from "../types/route";

// TODO(Zé): substituir por resultados vindos do motor de cálculo de rotas (GTFS).
export const MOCK_ROUTES: RouteOption[] = [
  {
    id: "route-1",
    priceEuros: 1.5,
    durationMinutes: 28,
    arrivalTime: "14:32",
    transfers: 1,
    legs: [
      {
        mode: "WALK",
        fromStop: "Origem",
        toStop: "Paragem Entrecampos",
        departureTime: "14:04",
        arrivalTime: "14:09",
        path: [],
      },
      {
        mode: "METRO",
        line: "Linha Amarela",
        fromStop: "Entrecampos",
        toStop: "Marquês de Pombal",
        departureTime: "14:12",
        arrivalTime: "14:20",
        path: [],
      },
      {
        mode: "BUS",
        line: "703",
        fromStop: "Marquês de Pombal",
        toStop: "Destino",
        departureTime: "14:24",
        arrivalTime: "14:32",
        path: [],
      },
    ],
  },
  {
    id: "route-2",
    priceEuros: 2.2,
    durationMinutes: 19,
    arrivalTime: "14:23",
    transfers: 0,
    legs: [
      {
        mode: "BUS",
        line: "36",
        fromStop: "Origem",
        toStop: "Destino",
        departureTime: "14:04",
        arrivalTime: "14:23",
        path: [],
      },
    ],
  },
];
