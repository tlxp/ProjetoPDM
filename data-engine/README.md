# Dados & Motor de Cálculo de Rotas (Zé)

Importação de feeds GTFS reais e motor de cálculo de rotas multimodal. É a peça de que as outras três áreas dependem — sem isto, o backend só tem dados mock.

**Cidade piloto: Covilhã** (rede urbana Covilhã Mobilidade/Transdev + ligações regionais que passam pela cidade — comboio Linha da Beira Baixa, Rede Expressos, FlixBus). Ver secção "Fontes de dados" abaixo para o que já está mapeado de cada uma.

## Preparar o ambiente

```
cd data-engine
python -m venv venv
venv\Scripts\activate   (Windows)  ou  source venv/bin/activate (mac/linux)
pip install -r requirements.txt
```

Para ler os horários da rede urbana (a maioria dos PDFs é imagem, não texto — ver secção 1 abaixo) é preciso também o **Tesseract OCR** instalado na máquina (não vem no `pip install`):

```
winget install --id UB-Mannheim.TesseractOCR -e     (Windows)
```

O modelo de português (`por.traineddata`) é descarregado automaticamente para `data/tessdata/` na primeira vez que `covilha_pdf_schedules.parse_schedule_pdf` corre OCR — não é preciso fazer nada à parte para isso. Sem o Tesseract instalado, as linhas que precisam de OCR falham com `PdfRequiresOCR` (mensagem explica como instalar) mas o resto do `explorer.py` continua a funcionar normalmente.

## Testar isoladamente

```
python src/main.py --origin-lat 38.7444 --origin-lng -9.1394 --dest-lat 38.7255 --dest-lng -9.1500
```

Por agora devolve uma rota mock em JSON — serve para validar o formato de saída antes do motor real estar pronto.

## Explorar os dados recolhidos

```
python src/explorer.py
```

CLI interativa que agrega as três fontes de dados (rede urbana, comboios CP, autocarros interurbanos) em três listas separadas e deixa escolher um item para ver o detalhe (paragens de uma linha urbana, itinerário completo de um comboio, ou a ligação interurbana). Primeira execução demora um pouco mais — descarrega e guarda em cache o feed GTFS da CP (`data/gtfs/cp/cp.zip`).

## Estrutura

```
src/
  explorer.py                CLI: agrega as 3 fontes numa lista por categoria + seleção para ver detalhes
  import_gtfs.py           download + leitura de feeds GTFS genéricos (.zip -> DataFrames)
  routing_engine.py         find_routes(origem, destino, hora) + Dijkstra sobre grafo de paragens
  pricing.py                 estimativa de preço por viagem (tarifa fixa por modo)
  models.py                   Coordinates/RouteLeg/RouteOption — mesmo contrato do backend
  main.py                      CLI para testar sem depender da API
  sources/
    covilha_api.py             cliente da API JSON (não oficial) da Covilhã Mobilidade — linhas, paragens, traçados
    covilha_pdf_schedules.py    download dos PDFs de horário por linha + extração da tabela (TODO: parsing)
    cp_gtfs.py                   download do feed GTFS oficial da CP (Linha da Beira Baixa) + filtro para a Covilhã (TODO)
    intercity_scraper.py         Rede Expressos / FlixBus — sem dados abertos, scraping por decidir (TODO)
data/
  gtfs/<operador>/                onde ficam os .zip GTFS descarregados (ex: gtfs/cp/cp.zip) — ignorado pelo git
  covilha/                          stops.json/routes.json/schedule_pdfs.json gerados por covilha_api.py — ignorado pelo git
  covilha/pdfs/                      PDFs de horário descarregados por linha — ignorado pelo git
```

## Fontes de dados — Covilhã e região

Pesquisa feita em 2026-09-28. Nenhum destes é um feed GTFS "de prateleira" para a rede urbana — teve de se investigar caso a caso.

### 1. Rede urbana — Covilhã Mobilidade (operada pela Transdev)

Não há GTFS oficial publicado (não consta em [dados.gov.pt](https://dados.gov.pt) nem em [MobilityDatabase.org](https://mobilitydatabase.org)). Em vez disso, o site [covilhamobilidade.pt](https://covilhamobilidade.pt) e a app oficial ("Covilhã Mobilidade", da Eleven Systems) consomem uma **API JSON pública mas não documentada**, descoberta inspecionando o bundle JS do site:

- `GET https://cov.elevensystems.pt/api/Stops` — todas as paragens (id, nome, lat/lon). Equivalente a `stops.txt`.
- `GET https://cov.elevensystems.pt/api/Routes` — as 16 linhas atuais (id, nome, cor). Equivalente a `routes.txt`.
- `GET https://cov.elevensystems.pt/api/Routes/{id}` — traçado da linha (polyline tipo Google, para o mapa) + sequência ordenada de paragens.
- `GET https://cov.elevensystems.pt/api/cms/Schedules/Career` — para cada linha, o link direto para o **horário oficial em PDF**.

Os horários reais por paragem (hora a hora) só existem nos PDFs. De 16 PDFs descarregados, só 3 (`UNI`, `12`, `SERRA`) têm texto real extraível por `pdfplumber` — os outros ~13 são páginas rasterizadas (imagem). `covilha_pdf_schedules.parse_schedule_pdf` trata os dois casos: texto real diretamente, e OCR (Tesseract em português, via `pytesseract` + `PyMuPDF` para extrair a imagem embutida sem re-renderizar a página) para os PDFs de imagem. **Testado em 2026-09-28: 16 das 16 linhas dão dados válidos** — `SERRA.pdf` (Serra Shuttle) tem um layout completamente diferente das outras 15 (sem códigos de calendário, ida/volta lado a lado em vez de tabelas separadas) e é tratado por um algoritmo de deteção dedicado, sem precisar de OCR — ver o docstring do módulo. Ver `src/sources/covilha_api.py` e `src/sources/covilha_pdf_schedules.py`.

⚠️ Esta API é pública mas não oficial — pode mudar sem aviso. Cachear localmente (é o que `covilha_api.py` já faz ao gravar `data/covilha/*.json`) e não fazer polling frequente.

### 2. Comboio regional — CP, Linha da Beira Baixa

A CP **publica um feed GTFS oficial e público**, atualizado diariamente:

```
https://publico.cp.pt/gtfs/gtfs.zip
```

(confirmado com `curl -I`: HTTP 200, ~300KB; também indexado no [Mobility Database](https://mobilitydatabase.org/feeds/gtfs/mdb-2057)). Cobre a rede nacional da CP, incluindo a Linha da Beira Baixa (Covilhã ↔ Lisboa / Guarda / Vilar Formoso) — não precisa de scraping, só descarregar e filtrar pelas paragens da Covilhã. A Covilhã (stop_id `94_54007`) é servida por 15 comboios/dia (IC + Regional), mas esse número varia por dia — `cp_gtfs.get_active_service_ids` cruza `calendar.txt` + `calendar_dates.txt` para só mostrar os que circulam mesmo num dia específico (ex: 0 comboios no Natal). Ver `src/sources/cp_gtfs.py`.

### 3. Autocarros interurbanos — Rede Expressos e FlixBus

Sem dados abertos/GTFS para nenhum dos dois:

- **Rede Expressos**: liga Sete Rios (Lisboa) à Covilhã (~3h25, a cada ~3h). O site bloqueia pedidos HTTP simples (403, provável Cloudflare) — scraping exigiria um browser real (Playwright/Selenium), decisão a discutir com a equipa antes de investir tempo.
- **FlixBus**: liga Porto (Campanhã + Aeroporto) ↔ Viseu ↔ Covilhã (2 partidas/dia por sentido). O site não bloqueia pedidos simples, pelo que scraping direto é mais viável aqui — por implementar.

Alternativa mais simples (dado que o MVP só precisa de 2-3 opções, não o horário completo do dia): fixar à mão as poucas partidas relevantes num ficheiro de config, sem scraping. Ver `src/sources/intercity_scraper.py`.

## Decisão em aberto: OpenTripPlanner vs motor próprio

O esqueleto de `routing_engine.py` assume um grafo próprio + Dijkstra sobre 2-3 linhas fixas (mais simples de arrancar). Se o prazo permitir, considerar antes o **OpenTripPlanner** (Java, open-source, recebe GTFS diretamente) — mais robusto mas com mais setup inicial. Discutir com a equipa antes de investir tempo num dos dois.

## Como os horários da rede urbana são extraídos (texto real + OCR)

Decisão tomada: **OCR (Tesseract)**, em vez de transcrição manual ou esperar por dados da Transdev — cobre as 16 linhas automaticamente, reprocessa sozinho se a Covilhã Mobilidade publicar novos PDFs, e não exige manutenção manual de uma lista estática.

`covilha_pdf_schedules.parse_schedule_pdf`:
1. Tenta texto real (`pdfplumber`) primeiro — funciona em `UNI.pdf`, `12.pdf` e `SERRA.pdf`.
2. Se não houver texto (ou a tabela não for encontrada nele — algumas linhas têm só o logo como texto real, ex: `11.pdf`), extrai a imagem embutida da página (com `PyMuPDF`, sem re-renderizar) e corre OCR em português sobre ela. Upscaling 3x + `--psm 6` foi essencial — o modo de segmentação automático do Tesseract falha ~80% de uma tabela larga e esparsa como esta.
3. Várias linhas têm **duas tabelas na mesma página** (ida em cima, volta em baixo, cada uma com o seu cabeçalho) — `_find_header_blocks` varre a página toda, não só a primeira tabela.
4. O emparelhamento das 2 linhas de cabeçalho (código de calendário + tipo de dia) é tolerante a pequenas contagens diferentes entre as duas (o OCR falha 1-3 células por vez, tipicamente na linha de letra mais pequena) — usa a linha com mais células como âncora e a outra por posição x mais próxima.

**Caso especial: `SERRA.pdf`** ("Serra Shuttle") tem um formato totalmente diferente — sem códigos E/FE/A/U/S/DF (diz só "TODOS OS DIAS") e ida/volta lado a lado na mesma linha em vez de tabelas separadas. Tem texto real (não precisa de OCR), mas `_find_header_blocks` não o reconhece — `_build_side_by_side_schedules` trata este caso como fallback: deteta o layout pela etiqueta "IDA"/"VOLTA" lado a lado, divide cada linha ao meio, e agrupa as posições x das horas em colunas por proximidade (`_cluster_column_x`) já que não há cabeçalho por coluna para emparelhar.

Nota: mesmo nos PDFs bem-sucedidos, o parser só encontra os "pontos de controlo" oficiais do horário (ex: 15 e 41 paragens em `12.pdf`/`UNI.pdf`) — não corresponde 1:1 às paragens físicas devolvidas por `covilha_api.get_route_detail` (que tem todas as paragens do traçado, incluindo as sem horário fixo, ex: 77 na linha 12). É normal — nem toda paragem física é um "ponto cronometrado" no horário oficial.

⚠️ OCR não é 100% infalível — validar visualmente contra o PDF original antes de confiar cegamente num valor específico em produção, sobretudo em linhas com poucas viagens/dia (mais sensíveis a um único erro de leitura).

## Por fazer

- [x] Escolher a cidade piloto e mapear as fontes de dados (Covilhã — ver secção acima)
- [x] Implementar `download_gtfs_feed` (genérico) e o cliente da API da Covilhã Mobilidade (`covilha_api.py`)
- [x] Implementar `cp_gtfs.filter_beira_baixa` + `list_covilha_departures`/`get_trip_detail`, testado com o feed real (15 comboios/dia servem a Covilhã)
- [x] Filtrar os comboios da CP por calendário real (`cp_gtfs.get_active_service_ids`) — já não mostra comboios que não circulam nesse dia
- [x] `explorer.py` — CLI que agrega as 3 fontes, filtra por hoje, e mostra detalhe por seleção
- [x] Implementar `covilha_pdf_schedules.parse_schedule_pdf` (texto real + OCR) — 16 de 16 linhas dão dados válidos, incluindo `SERRA.pdf` (layout dedicado, ver secção acima)
- [ ] Substituir a lista curada à mão em `intercity_scraper.KNOWN_DEPARTURES` por dados reais (decidir com a equipa: scraping da Rede Expressos/FlixBus vs. manter manual)
- [ ] Implementar `import_to_database` (combinar schema com o Diogo)
- [ ] Popular o `Graph` em `routing_engine.py` a partir dos dados reais (urbano + CP + interurbano)
- [ ] Gerar múltiplas opções de rota (não só a mais rápida) para os 3 critérios de ordenação
- [ ] Expor `find_routes` ao backend (endpoint interno, fila, ou script chamado via subprocess — a decidir com o Diogo)
