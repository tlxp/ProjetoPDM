import { SearchRoutesRequest, SearchRoutesResponse } from "../types/route";

const API_BASE_URL = "http://localhost:3000";

const MOCK_RESPONSE: SearchRoutesResponse = {
  options: [
    {
      id: "mock-1",
      priceEuros: 1.5,
      durationMinutes: 28,
      arrivalTime: "14:32",
      transfers: 1,
      legs: [
        {
          mode: "WALK",
          fromStop: "Localização atual",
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
  ],
};

// TODO(Diogo): substituir pelo endpoint real assim que a API estiver disponível.
export async function searchRoutes(
  request: SearchRoutesRequest
): Promise<SearchRoutesResponse> {
  try {
    const response = await fetch(`${API_BASE_URL}/rotas`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(request),
    });
    if (!response.ok) throw new Error(`API respondeu ${response.status}`);
    return await response.json();
  } catch (error) {
    console.warn("Backend indisponível, a usar dados mock:", error);
    return MOCK_RESPONSE;
  }
}
