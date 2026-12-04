import type { Coordinates } from "../types/route";

// TODO: ligar a um provider real (Mapbox Geocoding API ou Nominatim/OpenStreetMap, que é gratuito).
export async function geocode(address: string): Promise<Coordinates | null> {
  console.warn("geocode() ainda não está implementado:", address);
  return null;
}

// TODO: ligar ao mesmo provider escolhido acima.
export async function reverseGeocode(coords: Coordinates): Promise<string | null> {
  console.warn("reverseGeocode() ainda não está implementado:", coords);
  return null;
}
