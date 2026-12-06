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
  ../schema.sql                  tabelas do Supabase (locais, rotas)
  types/route.ts                contrato partilhado com o mobile
```

## Por fazer

- [x] `POST /rotas` lê do Supabase (`schema.sql` corrido uma vez; dados carregados por `data-engine/src/export_db.py`; `SUPABASE_URL` e `SUPABASE_SECRET_KEY` no `.env`; Node >= 20.12). Só cidade -> Covilhã, a 8 horas fixas; origem/destino ligados ao local do catálogo mais próximo (até 15 km), senão `options: []`
- [ ] Ligar `autocompleteController` ao geocoding do Robalo
- [ ] Validação de input mais robusta e tratamento de erros
