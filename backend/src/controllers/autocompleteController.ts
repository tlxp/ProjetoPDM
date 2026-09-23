import { Request, Response } from "express";

const MOCK_PLACES = [
  { name: "Entrecampos, Lisboa", lat: 38.7444, lng: -9.1394 },
  { name: "Marquês de Pombal, Lisboa", lat: 38.7255, lng: -9.1500 },
  { name: "Saldanha, Lisboa", lat: 38.7331, lng: -9.1447 },
];

// TODO(Robalo): substituir por geocoding real (Mapbox/Nominatim).
export function getAutocomplete(req: Request, res: Response) {
  const query = String(req.query.q ?? "").toLowerCase();

  const matches = query
    ? MOCK_PLACES.filter((place) => place.name.toLowerCase().includes(query))
    : MOCK_PLACES;

  return res.json({ results: matches });
}
