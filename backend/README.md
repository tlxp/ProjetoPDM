# Backend/API

API REST desenvolvida em Node.js, Express e TypeScript.

## Arquitetura

A aplicação está organizada em três componentes:

- **Android:** aplicação móvel que envia pedidos ao backend.
- **Backend Node.js:** recebe os pedidos e encaminha-os para o motor Python.
- **Motor Python:** calcula percursos e consulta os dados de transportes armazenados no PostgreSQL (Neon).

## Requisitos

- Node.js e npm
- Python 3
- PostgreSQL através do Neon

## Configuração

Na pasta `backend`, criar um ficheiro `.env` com:

```env
DATABASE_URL=URL_DE_LIGACAO_A_NEON
```

A variável `DATABASE_URL` é utilizada pelo motor Python para carregar os dados do Neon.

## Executar o projeto

É necessário iniciar os dois servidores.

### 1. Motor Python

```bash
cd data-engine
source venv/bin/activate
python src/server.py
```

O motor fica disponível em `http://127.0.0.1:8001`.

### 2. Backend Node.js

Noutro terminal:

```bash
cd backend
npm install
npm run dev
```

O backend fica disponível em `http://localhost:3000`.

## Endpoints

### GET /health

Verifica se o backend está ativo.

### GET /autocomplete?q=texto

Encaminha a pesquisa de paragens para o motor Python.

### POST /rotas

Encaminha o pedido de cálculo de percursos para o motor Python.

Exemplo:

```json
{
  "origin": {
    "lat": 40.280,
    "lng": -7.500
  },
  "destination": {
    "lat": 38.722,
    "lng": -9.139
  },
  "sortBy": "DURATION"
}
```

O campo `sortBy` permite ordenar os resultados por `PRICE`, `DURATION` ou `ARRIVAL`.

## Estrutura

```text
backend/
  src/
    config/
      database.ts
      testDatabase.ts
    controllers/
      autocompleteController.ts
      rotasController.ts
    data/
      mockRoutes.ts
    routes/
      autocomplete.ts
      rotas.ts
    types/
      route.ts
    index.ts
```

## Base de dados

A estrutura SQL encontra-se em `database/schema/001_initial_schema.sql`.

Os dados são carregados para o Neon através dos importadores existentes em `data-engine/src/`.

Os importadores da Covilhã, CP e transportes interurbanos devem ser executados de acordo com as dependências entre paragens e partidas.

Os importadores só devem gravar alterações quando executados com a opção `--apply`.
