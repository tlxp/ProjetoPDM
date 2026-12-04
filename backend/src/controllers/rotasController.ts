import { Request, Response } from "express";
import { SearchRoutesRequest, RouteOption } from "../types/route";
import { MOCK_ROUTES } from "../data/mockRoutes";

function sortRoutes(routes: RouteOption[], sortBy: SearchRoutesRequest["sortBy"]): RouteOption[] {
  const sorted = [...routes];
  switch (sortBy) {
    case "PRICE":
      return sorted.sort((a, b) => a.priceEuros - b.priceEuros);
    case "ARRIVAL":
      return sorted.sort((a, b) => a.arrivalTime.localeCompare(b.arrivalTime));
    case "DURATION":
    default:
      return sorted.sort((a, b) => a.durationMinutes - b.durationMinutes);
  }
}

const ENGINE_URL = process.env.ENGINE_URL ?? "http://127.0.0.1:8001";

export async function postRotas(req: Request, res: Response) {
  const body = req.body as Partial<SearchRoutesRequest>;

  if (!body.origin || !body.destination) {
    return res.status(400).json({ error: "origin e destination são obrigatórios" });
  }

  // TODO(Zé): chamar o motor de cálculo de rotas em vez de MOCK_ROUTES.
  const options = sortRoutes(MOCK_ROUTES, body.sortBy ?? "DURATION");

  return res.json({ options });
}
