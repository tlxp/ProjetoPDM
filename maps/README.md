# Mapas & Geolocalização (Robalo)

App Expo standalone para desenvolver e testar o componente de mapa de forma isolada, antes de ser integrado na app principal (`mobile/`).

## Correr o projeto

```
cd maps
npm install
npm start
```

Mostra um mapa com uma rota de exemplo fixa (Entrecampos → Marquês de Pombal).

## Estrutura

```
src/
  components/RouteMap.tsx   recebe legs (rota) e desenha linha + marcadores + zoom automático
  services/geocoding.ts     geocode/reverseGeocode (por implementar)
  types/route.ts            subconjunto do contrato partilhado com mobile/backend
```

## Decisão pendente: SDK de mapa

Este esqueleto usa `react-native-maps` (Google Maps no Android, Apple Maps no iOS), mas o Android exige uma chave de API do Google Maps em `app.json` (`expo.android.config.googleMaps.apiKey`) — ver [Google Cloud Console](https://console.cloud.google.com/).

Alternativa sem cartão de crédito, conforme o plano do MVP: Mapbox ou Leaflet + OpenStreetMap. Se a equipa optar por isso, trocar a implementação de `RouteMap.tsx` mantendo a mesma interface (`legs: RouteLeg[]`) para não quebrar a integração com o mobile.

## Por fazer

- [ ] Confirmar SDK de mapa (Google Maps vs Mapbox/OSM) e obter chave de API se necessário
- [ ] Implementar `geocode`/`reverseGeocode` com o provider escolhido
- [ ] Integrar `RouteMap` em `mobile/src/screens/RouteDetailScreen.tsx`
- [ ] Diferenciar visualmente segmentos a pé vs transporte (linha tracejada?)
