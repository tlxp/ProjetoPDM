# Backend/API (Diogo)

API REST em Node.js + Express + TypeScript.

## Correr o projeto

```
cd backend
npm install
npm run dev
```

## Endpoints

### `POST /rotas`

Request:

```json
{
  "origin": { "lat": 38.7444, "lng": -9.1394 },
  "destination": { "lat": 38.7255, "lng": -9.1500 },
  "sortBy": "DURATION"
}
```

Response:

```json
{ "options": [ { "id": "...", "priceEuros": 1.5, "durationMinutes": 28, "arrivalTime": "14:32", "transfers": 1, "legs": [ ... ] } ] }
```

`sortBy` aceita `PRICE`, `DURATION` ou `ARRIVAL`.

### `GET /autocomplete?q=texto`

Devolve `{ "results": [ { "name": "...", "lat": ..., "lng": ... } ] }`.

## Estrutura

```
src/
  index.ts                     bootstrap do Express
  routes/                       definição das rotas HTTP
  controllers/                  lógica de cada endpoint
  data/mockRoutes.ts            dados de exemplo (a substituir pelo motor de rotas do Zé)
  types/route.ts                contrato partilhado com o mobile
```

## Por fazer

- [ ] Ligar `rotasController` ao motor de cálculo de rotas do Zé em vez de `mockRoutes.ts`
- [ ] Base de dados real para paragens/linhas/horários (PostgreSQL/PostGIS)
- [ ] Ligar `autocompleteController` ao geocoding do Robalo
- [ ] Validação de input mais robusta e tratamento de erros
