# TODO

## Base de dados de rotas e preços (Diogo) — feita (backend/data/rotas.db); falta servidor e app

Objetivo: a app "Chegar à Covilhã" funcionar sem o motor Python a correr, lendo rotas e preços da BD.

- [x] Criar a BD e o esquema (paragens, linhas, horários, preços, rotas pré-calculadas).
- [x] Tabela de rotas pré-calculadas: origem (cidade), destino (Covilhã), hora de partida, preço, duração, chegada, transbordos e troços (modo, linha, paragens, horas, caminho).
- [x] O Zé gera a tabela com o motor atual (`data-engine/src/server.py` ou `routing_engine.py`), para as cidades de `PlaceCatalog.cities`.
- [x] `POST /rotas` do backend (`backend/src/controllers/rotasController.ts`) lê da BD em vez de chamar o motor (`ENGINE_URL`).
- [ ] Pôr o backend e a BD num servidor, para a app funcionar sem o PC (hoje `adb reverse` + motor local).
- [ ] Apontar a app ao backend: `AppConfig.BASE_URL` em `android/.../data/RoutesRepository.kt`.

Fora desta fase: "Dentro da Covilhã" e moradas livres continuam a precisar do motor (há combinações a mais para pré-calcular).
