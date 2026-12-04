# 🚌 App de Transportes Públicos Agregados

Trabalho de grupo (PDM) — MVP de uma app que calcula rotas de transporte público (autocarro, metro, comboio) entre uma origem e um destino, mostrando opções ordenadas por preço, tempo e hora de chegada, com o trajeto desenhado num mapa.

## Divisão da equipa

| Pessoa | Papel | Branch |
|---|---|---|
| Afonso | 📱 Frontend / UI Mobile | `afonso-frontend` |
| Diogo | 🗄️ Backend / API | `diogo-backend` |
| Robalo | 🗺️ Mapas & Geolocalização | `robalo-mapas` |
| Zé | ⚙️ Dados & Motor de Cálculo de Rotas | `ze-dados-rotas` |

## Âmbito do MVP

- Pesquisa de origem → destino (texto ou localização atual)
- Lista de 2–3 opções de rota ordenadas por critério (mais barato / mais rápido / chegada mais cedo)
- Detalhe de uma rota: modos de transporte, tempos, preço estimado, nº de transbordos
- Mapa com o trajeto desenhado (linha da rota + paragens)
- Dados de uma cidade (Covilhã: rede urbana Covilhã Mobilidade/Transdev + ligação regional por comboio, Linha da Beira Baixa)

Fora do MVP: tempo real, compra de bilhetes, notificações push, multi-cidade, contas de utilizador, modo offline.

## Arquitetura

App Mobile → Backend/API → Motor de cálculo de rotas (GTFS + OpenTripPlanner) → resultado devolvido ao mobile, desenhado no mapa via SDK de mapas.

## Responsabilidades por pessoa

**Afonso — Frontend/UI Mobile**
Ecrã de pesquisa (origem/destino, GPS), lista de resultados, ecrã de detalhe da rota, filtros de ordenação, estados de loading/erro/vazio, navegação. Stack sugerida: React Native / Flutter / Expo.

**Diogo — Backend/API**
API REST (`POST /rotas`), autocomplete de moradas, base de dados de paragens/linhas/horários, integração com o motor de rotas, ordenação/filtragem de resultados, documentação da API. Stack sugerida: Node.js+Express ou Python+FastAPI, PostgreSQL/PostGIS.

**Robalo — Mapas & Geolocalização**
Integração do SDK de mapa, desenho do trajeto e marcadores de paragens/transbordos, geocoding e reverse geocoding, zoom automático ao trajeto. Stack sugerida: Mapbox ou Leaflet + OpenStreetMap.

**Zé — Dados & Motor de Cálculo de Rotas**
Download e importação dos dados de transportes da Covilhã (rede urbana Covilhã Mobilidade/Transdev, GTFS da CP para a Linha da Beira Baixa, ligações interurbanas Rede Expressos/FlixBus), motor de cálculo multimodal (OpenTripPlanner ou Dijkstra simplificado), estimativa de preços, critérios de ordenação, exposição dos dados à API. Esta é a peça crítica de quem as outras três dependem — começar por aqui.

## Cronograma (5 semanas)

1. Âmbito definido · GTFS explorado · esquema da API · wireframes · SDK de mapa testado
2. Cálculo de rota a funcionar (mesmo que feio) · API com dados mock · ecrãs estáticos · rota fixa no mapa
3. Integração: API ↔ motor de rotas real ↔ frontend ↔ mapa dinâmico
4. Testes ponta-a-ponta, tratamento de erros, polimento de UI
5. Buffer: bugs e preparação da demo
