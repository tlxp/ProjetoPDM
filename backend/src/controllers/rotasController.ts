import { Request, Response } from "express";
import { SearchRoutesRequest, RouteOption, Coordinates } from "../types/route";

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

// Lê do Supabase (tabelas de schema.sql) via REST com a secret key, que só vive no servidor.
async function query<T>(table: string, params: string): Promise<T[]> {
  const res = await fetch(`${process.env.SUPABASE_URL}/rest/v1/${table}?${params}`, {
    headers: { apikey: process.env.SUPABASE_SECRET_KEY ?? "" },
  });
  if (!res.ok) throw new Error(`Supabase ${table}: ${res.status} ${await res.text()}`);
  return (await res.json()) as T[];
}

const MAX_MATCH_METERS = 15_000; // morada livre -> local do catálogo mais próximo (estação/paragem)

function metersBetween(a: Coordinates, b: Coordinates): number {
  const dLat = (a.lat - b.lat) * 111_320;
  const dLng = (a.lng - b.lng) * 111_320 * Math.cos((a.lat * Math.PI) / 180);
  return Math.hypot(dLat, dLng);
}

function nearestPlace(places: { nome: string; lat: number; lng: number }[], point: Coordinates): string | null {
  let best: { nome: string; d: number } | null = null;
  for (const p of places) {
    const d = metersBetween(point, p);
    if (d <= MAX_MATCH_METERS && (!best || d < best.d)) best = { nome: p.nome, d };
  }
  return best?.nome ?? null;
}

/** "now" | "HH:MM" | "YYYY-MM-DDTHH:MM" -> "HH:MM". */
function timeOfDay(departureTime: string | undefined): string | null {
  if (!departureTime || departureTime === "now") return new Date().toTimeString().slice(0, 5);
  const m = departureTime.match(/^(?:\d{4}-\d{2}-\d{2}T)?(\d{2}:\d{2})$/);
  return m ? m[1] : null;
}

export async function postRotas(req: Request, res: Response) {
  const body = req.body as Partial<SearchRoutesRequest>;

  if (!body.origin || !body.destination) {
    return res.status(400).json({ error: "origin e destination são obrigatórios" });
  }
  const time = timeOfDay(body.departureTime);
  if (!time) {
    return res.status(400).json({ error: 'departureTime tem de ser "now", "HH:MM" ou "YYYY-MM-DDTHH:MM"' });
  }

  try {
    const places = await query<{ nome: string; lat: number; lng: number }>("locais", "select=nome,lat,lng");
    const origem = nearestPlace(places, body.origin);
    const destino = nearestPlace(places, body.destination);
    if (!origem || !destino) return res.json({ options: [] });

    const rows = await query<{ partida: string; opcao: RouteOption }>(
      "rotas",
      `select=partida,opcao&origem=eq.${encodeURIComponent(origem)}&destino=eq.${encodeURIComponent(destino)}`,
    );
    // shortcut: só há rotas cidade -> Covilhã, em 8 horas fixas e para um dia útil; recalcular com export_db.py quando os horários mudarem.
    const slots = [...new Set(rows.map((r) => r.partida))].sort();
    const slot = slots.find((s) => s >= time) ?? slots[0];
    const options = sortRoutes(rows.filter((r) => r.partida === slot).map((r) => r.opcao), body.sortBy ?? "DURATION");
    return res.json({ options });
  } catch (err) {
    console.error(err);
    return res.status(502).json({ error: "erro ao ler a base de dados" });
  }
}
