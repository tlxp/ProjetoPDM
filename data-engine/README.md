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

Para correr os testes: `pip install -r requirements-dev.txt` e depois `python -m pytest tests` (os testes com dados reais saltam sozinhos se ainda não correste o bootstrap).

## Descarregar os dados

```
python src/bootstrap.py            # só o que falta
python src/bootstrap.py --refresh  # volta a descarregar tudo
```

Descarrega paragens/linhas/traçados da Covilhã Mobilidade, os 16 PDFs de horário, o feed GTFS da CP e extrai os horários dos PDFs (OCR — demora uns minutos na primeira vez; o resultado fica em cache em `data/covilha/schedules.json`).

## Calcular rotas

```
python src/main.py --origin-lat 40.2845 --origin-lng -7.5130 --dest-lat 40.2775 --dest-lng -7.4961 --depart 08:30
```

`--depart` aceita `now` (por omissão), `HH:MM` ou `YYYY-MM-DDTHH:MM`. Devolve até 3 opções em JSON no formato do contrato do backend (`backend/src/types/route.ts`): a **mais rápida**, a **mais barata** e a de **chegada mais cedo** (sem repetir o mesmo percurso).

### Ligação ao backend (Diogo)

```
python src/server.py --port 8001
```

Serviço HTTP (só biblioteca standard) com o mesmo contrato do `POST /rotas` do backend — o `rotasController.ts` só tem de reencaminhar o body:

```ts
// backend/src/controllers/rotasController.ts (em vez de MOCK_ROUTES)
const r = await fetch("http://127.0.0.1:8001/rotas", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(req.body), // { origin, destination, departureTime?, sortBy? }
});
return res.status(r.status).json(await r.json()); // { options: RouteOption[] } ou { error }
```

`GET /health` devolve `{"status":"ok"}`. Pedidos inválidos dão 400 com `{"error": "..."}`. O servidor pré-carrega os horários ao arrancar (~5 s).

## Explorar os dados recolhidos

```
python src/explorer.py
```

CLI interativa que agrega as três fontes de dados (rede urbana, comboios CP, autocarros interurbanos) em três listas separadas e deixa escolher um item para ver o detalhe (paragens de uma linha urbana, itinerário completo de um comboio, ou a ligação interurbana). Primeira execução demora um pouco mais — descarrega e guarda em cache o feed GTFS da CP (`data/gtfs/cp/cp.zip`).

## Estrutura

```
src/
  bootstrap.py                descarrega e prepara todos os dados
  explorer.py                 CLI interativa: as 3 fontes numa lista por categoria + detalhe
  main.py                     CLI para calcular rotas sem depender da API
  server.py                   serviço HTTP (POST /rotas) para o backend
  routing_engine.py           RAPTOR + find_routes(origem, destino, hora) -> até 3 RouteOption
  network.py                  rede normalizada (paragens + viagens com horas) das 3 fontes
  calendar_pt.py              feriados, período escolar e tipo de dia (U/S/DF) — escolhe as colunas dos PDFs
  pricing.py                  estimativa de preço (ver pressupostos abaixo)
  models.py                   Coordinates/RouteLeg/RouteOption — mesmo contrato do backend
  import_gtfs.py              download + leitura de feeds GTFS genéricos; import_to_database (SQLite)
  sources/
    covilha_api.py            cliente da API JSON (não oficial) da Covilhã Mobilidade
    covilha_pdf_schedules.py  download dos PDFs + extração das tabelas (texto real + OCR) + cache
    covilha_timetable.py      horários dos PDFs -> viagens (associa paragens, interpola, filtra o dia)
    cp_gtfs.py                feed GTFS da CP + comboios que passam na Covilhã -> viagens
    cp_fares.py               tarifário oficial CP (PDF -> cp_fares.json) para o preço dos comboios
    intercity_scraper.py      FlixBus / Rede Expressos curados à mão -> viagens
tests/                        pytest (rede sintética + testes com dados reais)
data/                         tudo o que é descarregado/gerado — ignorado pelo git
```

## Como funciona o motor de rotas

Decisão tomada: **motor próprio (RAPTOR)** em vez de OpenTripPlanner — não precisa de Java nem de re-gerar grafos, arranca em segundos e é fácil de testar. Se o âmbito crescer para várias cidades, vale a pena reavaliar o OTP.

1. `network.build_network(dia)` junta as três fontes em paragens + viagens (minutos desde a meia-noite) para o dia pedido **e** o anterior/seguinte, para as viagens depois da meia-noite funcionarem.
2. `routing_engine.Router` agrupa as viagens em *patterns* e liga paragens a menos de 400 m por transbordos a pé.
3. Origem/destino ligam-se às paragens a ≤ 1,2 km (≤ 2 km se não houver nenhuma) com tempo a pé (4,5 km/h, percurso 1,3× a linha reta).
4. O RAPTOR calcula, por número de viagens, a chegada mais cedo. Corre-se para cada subconjunto de tipos de serviço (urbano/comboio/interurbano — é assim que aparece a opção "mais barata", sem comboio) e para várias horas de partida (até 3 h depois do pedido, adiando a saída até ao último momento que ainda apanha a mesma chegada).
5. Dos candidatos escolhe-se a mais rápida (duração contada desde que se sai de casa), a mais barata e a de chegada mais cedo, sem repetir o mesmo percurso longo.

### Pressupostos e limitações (importante para a demo)

- **Horários urbanos**: os PDFs só têm os "pontos de controlo". As paragens intermédias recebem hora **interpolada** pela distância — o autocarro pode passar uns minutos antes/depois. Colunas com cabeçalho ilegível pelo OCR e pontos fisicamente impossíveis (> 60 km/h) são descartados, por isso algumas viagens perdem-se (linha 12: 15 das 21). Verificação automática dos ~6 400 horários lidos: nenhum fora de ordem dentro da mesma viagem e nenhuma coluna vazia (leituras impossíveis, como `23:93`, são descartadas). Conferi à vista os PDFs 11, 21A e 22 — a linha 11 (Ida e Volta) bate valor a valor; **as restantes 13 linhas não foram conferidas à mão**.
- **Calendário**: período escolar (colunas `E`/`FE`) do ano letivo 2026/27 com as datas oficiais (Despacho n.º 10430/2026, segundo a imprensa — confirmar no Diário da República); anos anteriores/seguintes usam uma aproximação. Feriados nacionais + feriado municipal da Covilhã (20 de outubro, segundo a Wikipédia; assume-se horário de feriado).
- **Preços** (`pricing.py`, bilhete simples adulto, sem descontos):
  - Autocarro urbano: **1,85 €** por viagem (tarifário 2026 da Covilhã Mobilidade, bilhete de bordo). Serra Shuttle na subida à serra: 6,20 € (metade do ida e volta de 12,40 €, aproximação).
  - Comboio: **tabelas oficiais da CP** (preços de 01/01/2026, Intercidades em 2ª classe e Regional), extraídas dos PDFs para `src/sources/cp_fares.json` — ex: Lisboa Oriente–Covilhã 19,80 € (IC) / 18,95 € (Regional). Regenerar com `python src/sources/cp_fares.py`.
  - FlixBus/Rede Expressos: **sem tarifário público** — estimativa 0,05 €/km (Covilhã–Porto ≈ 12 €). A imprensa fala em bilhetes FlixBus desde 4,99 €; o preço real varia com a antecedência.
- **Interurbano**: só as partidas FlixBus com hora exata (10:55 e 20:50 da Covilhã; 06:20 Campanhã, 15:30 Aeroporto — dos anúncios de lançamento da linha) entram no motor. A página da FlixBus mostra outras horas (7:25–18:10), por isso conferir na app. A Rede Expressos fica fora: só há frequência (~3 h, 3h25) e horas soltas em agregadores (Omio: Sete Rios 17:30 e 23:30), sem fonte oficial — o site bloqueia pedidos automáticos. Coordenadas dos terminais aproximadas.
- **Cobertura**: só a Covilhã e as paragens dos comboios que a servem (Lisboa, Guarda, Castelo Branco…). Fora disso (ex: centro da Guarda) devolve lista vazia.
- A API da Covilhã Mobilidade é pública mas **não oficial** e dá 403 ao User-Agent por omissão do `requests` — `covilha_api.HEADERS` resolve; pode mudar sem aviso.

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

**Decisão tomada:** sem scraping — o MVP só precisa de 2-3 opções, por isso as poucas partidas relevantes ficam curadas à mão em `KNOWN_DEPARTURES` (`src/sources/intercity_scraper.py`) e entram no motor como viagens. Para acrescentar uma partida basta uma linha nessa lista.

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
- [x] Implementar `download_gtfs_feed` (genérico) e o cliente da API da Covilhã Mobilidade (`covilha_api.py`) — corrigido o 403 (User-Agent)
- [x] Feed da CP filtrado por calendário real + `explorer.py`
- [x] `covilha_pdf_schedules.parse_schedule_pdf` (texto real + OCR) — 16 de 16 linhas dão dados + cache em `schedules.json`. Corrigido: linha 11 (título enganava o parser) e tabelas de 1 só viagem (Ida das linhas 21A, 24 e 25)
- [x] Interurbano: decidido manter curado à mão; entra no motor
- [x] `import_to_database` — grava as tabelas GTFS em SQLite (`data/transport.db`)
- [x] Rede normalizada (urbano + CP + interurbano) e motor RAPTOR com transbordos a pé, horas reais e `departure_time`
- [x] 3 opções (mais rápida / mais barata / chegada mais cedo) e preço estimado
- [x] Preços validados com os tarifários oficiais 2026 (CP e Covilhã Mobilidade); calendário escolar 2026/27 e feriado municipal
- [x] Serviço HTTP `src/server.py` para o backend
- [x] Testes automáticos (`python -m pytest tests`)
- [ ] **Ligar o `rotasController.ts` do Diogo ao serviço** (snippet acima) — mudança na branch dele
- [ ] **Schema PostgreSQL/PostGIS** — a decidir com o Diogo; hoje o `import_to_database` grava SQLite
- [ ] Horas reais da Rede Expressos e confirmação dos horários FlixBus (precisam de fonte oficial ou de um browser real)
- [ ] Substituir a interpolação das paragens intermédias por horas reais se a Covilhã Mobilidade publicar GTFS
- [ ] Se o âmbito crescer além da Covilhã: reavaliar OpenTripPlanner
