# Dados & Motor de Cálculo de Rotas (Zé)

Importação de feeds GTFS reais e motor de cálculo de rotas multimodal. É a peça de que as outras três áreas dependem — sem isto, o backend só tem dados mock.

## Preparar o ambiente

```
cd data-engine
python -m venv venv
venv\Scripts\activate   (Windows)  ou  source venv/bin/activate (mac/linux)
pip install -r requirements.txt
```

## Testar isoladamente

```
python src/main.py --origin-lat 38.7444 --origin-lng -9.1394 --dest-lat 38.7255 --dest-lng -9.1500
```

Por agora devolve uma rota mock em JSON — serve para validar o formato de saída antes do motor real estar pronto.

## Estrutura

```
src/
  import_gtfs.py     download + leitura de feeds GTFS (.zip -> DataFrames)
  routing_engine.py   find_routes(origem, destino, hora) + Dijkstra sobre grafo de paragens
  pricing.py           estimativa de preço por viagem (tarifa fixa por modo)
  models.py             Coordinates/RouteLeg/RouteOption — mesmo contrato do backend
  main.py                CLI para testar sem depender da API
data/gtfs/              onde colocar os .zip GTFS descarregados (ignorado pelo git)
```

## Fontes de dados GTFS (Lisboa)

- Carris e Metro de Lisboa: [dados.gov.pt](https://dados.gov.pt)
- Catálogo agregado com validação de qualidade: [MobilityDatabase.org](https://mobilitydatabase.org)

## Decisão em aberto: OpenTripPlanner vs motor próprio

O esqueleto de `routing_engine.py` assume um grafo próprio + Dijkstra sobre 2-3 linhas fixas (mais simples de arrancar). Se o prazo permitir, considerar antes o **OpenTripPlanner** (Java, open-source, recebe GTFS diretamente) — mais robusto mas com mais setup inicial. Discutir com a equipa antes de investir tempo num dos dois.

## Por fazer

- [ ] Escolher e descarregar os feeds GTFS (Carris + Metro Lisboa) para `data/gtfs/`
- [ ] Implementar `download_gtfs_feed` e `import_to_database` (combinar schema com o Diogo)
- [ ] Popular o `Graph` em `routing_engine.py` a partir dos dados GTFS reais
- [ ] Gerar múltiplas opções de rota (não só a mais rápida) para os 3 critérios de ordenação
- [ ] Expor `find_routes` ao backend (endpoint interno, fila, ou script chamado via subprocess — a decidir com o Diogo)
