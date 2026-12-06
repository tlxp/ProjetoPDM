# 🚌 Covilhã Desloca — App de Transportes Públicos Agregados

Trabalho de grupo (PDM) — MVP de uma app que ajuda as pessoas a **chegar à Covilhã** (de outras cidades) e a **deslocar-se dentro da Covilhã**. Calcula rotas de transporte público (autocarro urbano e interurbano, comboio) entre uma origem e um destino, mostrando opções ordenadas por preço, tempo e hora de chegada, com o trajeto desenhado num mapa.

## Divisão da equipa

| Pessoa | Papel | Branch |
|---|---|---|
| Afonso | 📱 Frontend / UI Mobile | `afonso-frontend` |
| Robalo | 🗺️ Mapas & Geolocalização | `robalo-mapas` |
| Zé | ⚙️ Dados, Motor de Cálculo de Rotas & Backend | `ze-dados-rotas` |

## Âmbito do MVP

- Dois modos: **Chegar à Covilhã** (a partir de outra cidade) e **Dentro da Covilhã**
- Pesquisa de origem → destino (texto, escolher no mapa ou localização atual)
- Lista de 2–3 opções de rota ordenadas por critério (mais barato / mais rápido / chegada mais cedo)
- Detalhe de uma rota: modos de transporte, tempos, preço estimado, nº de transbordos
- Mapa com o trajeto desenhado (linha da rota + paragens)
- Dados da Covilhã: Covilhã Mobilidade (rede urbana), CP (Linha da Beira Baixa), Rede Expressos e FlixBus

Fora do MVP: tempo real, compra de bilhetes, notificações push, multi-cidade, contas de utilizador, modo offline.

## Arquitetura

Motor de cálculo de rotas (GTFS + RAPTOR próprio, em `data-engine/`) → rotas pré-calculadas guardadas no Supabase (backend) → App Mobile, que chama a função `rotas` e desenha o resultado no mapa via SDK de mapas.

## Responsabilidades por pessoa

**Afonso — Frontend/UI Mobile**
Ecrã de pesquisa (origem/destino, GPS), lista de resultados, ecrã de detalhe da rota, filtros de ordenação, estados de loading/erro/vazio, navegação. Stack: **Kotlin + Jetpack Compose (Android Studio)**, em `android/`. A pasta `mobile/` é o scaffold inicial em React Native, que ficou de parte.

**Robalo — Mapas & Geolocalização**
Integração do SDK de mapa, desenho do trajeto e marcadores de paragens/transbordos, geocoding e reverse geocoding, zoom automático ao trajeto. Stack sugerida: Mapbox ou Leaflet + OpenStreetMap.

**Zé — Dados, Motor de Cálculo de Rotas & Backend**
Download e importação dos dados de transportes da Covilhã (rede urbana Covilhã Mobilidade/Transdev, GTFS da CP para a Linha da Beira Baixa, ligações interurbanas Rede Expressos/FlixBus), motor de cálculo multimodal (RAPTOR próprio, em `data-engine/`), estimativa de preços, critérios de ordenação, exposição dos dados à API (`data-engine/src/server.py`). Também é dele o **backend**: a base de dados de rotas no Supabase (`backend/schema.sql`, com a função `rotas` que a app chama), o carregamento dos dados (`data-engine/src/export_db.py`) e a API Express em `backend/`. Esta é a peça crítica de que as outras áreas dependem — começar por aqui.

## Cronograma (5 semanas)

1. Âmbito definido · GTFS explorado · esquema da API · wireframes · SDK de mapa testado
2. Cálculo de rota a funcionar (mesmo que feio) · API com dados mock · ecrãs estáticos · rota fixa no mapa
3. Integração: API ↔ motor de rotas real ↔ frontend ↔ mapa dinâmico
4. Testes ponta-a-ponta, tratamento de erros, polimento de UI
5. Buffer: bugs e preparação da demo

## App Android (`android/`)

Frontend em Kotlin + Jetpack Compose que implementa os wireframes: Início, Planear viagem, Escolher no mapa, Resultados, Detalhe da rota e os estados (a carregar, sem resultados, sem ligação, localização negada). O Início tem ainda a secção **Companhias** (Rede Expressos, FlixBus, CP, Covilhã Mobilidade).

### Instalar e correr

**O caminho normal (só a app)** — a app lê as rotas do Supabase, por isso não precisa de backend, de Python nem de chaves tuas:

| Precisas de | Para quê |
|---|---|
| [Android Studio](https://developer.android.com/studio) recente (a versão que suporta o Android Gradle Plugin 9.4 e `compileSdk 37`) | Compilar e instalar. Já traz o JDK e o Gradle (descarrega o Gradle 9.6 sozinho no primeiro sync) |
| Android SDK Platform 37 | Android Studio → **Settings → Languages & Frameworks → Android SDK**. Normalmente instala-se sozinho no primeiro sync |
| Telemóvel Android 8.0+ (`minSdk 26`) ou emulador | Correr a app. Não precisa de Google Play Services (sem eles usa a localização do sistema) |
| Internet | Rotas (Supabase), mapa (OpenFreeMap) e pesquisa de moradas (Nominatim) |

1. `git clone https://github.com/tlxp/ProjetoPDM.git` (a branch `main` tem tudo).
2. No Android Studio: **File → Open** e escolher a pasta **`android/`** (não a raiz do repositório).
3. Esperar pelo Gradle Sync (a primeira vez demora, descarrega dependências).
4. Ligar o telemóvel por USB com a **depuração USB** ligada (Definições → Opções de programador), ou criar um emulador. Carregar em **Run ▶**.

Sem Android Studio, só por linha de comandos (precisas do JDK 17+ e do Gradle 9+; o repositório não traz o `gradlew`):

```
cd android
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**Para regenerar a base de dados de rotas (só quem mantém os dados)** — não é preciso para correr a app:

| Precisas de | Para quê |
|---|---|
| Python 3.10+ (testado com 3.12) | Motor de rotas em `data-engine/` |
| [Tesseract OCR](https://github.com/UB-Mannheim/tesseract/wiki) (`winget install --id UB-Mannheim.TesseractOCR -e`) | Ler os horários urbanos, que são PDFs em imagem |
| Um projeto no [Supabase](https://supabase.com) | Guardar as rotas |

```
cd data-engine
python -m venv venv && venv\Scripts\activate       # Linux/macOS: source venv/bin/activate
pip install -r requirements.txt
python src/bootstrap.py                            # descarrega os dados (1.ª vez demora, usa OCR)
```

Depois, no Supabase: **SQL Editor** → colar e correr `backend/schema.sql`. Criar `backend/.env` (ignorado pelo git) com `SUPABASE_URL` e `SUPABASE_SECRET_KEY` (Project Settings → API Keys; a secret key nunca vai para o git nem para a app) e correr `python src/export_db.py` (uns 10 minutos, usa todos os núcleos). Se for um projeto novo, pôr o URL e a *publishable key* em `AppConfig` (`android/.../data/RoutesRepository.kt`) e voltar a compilar a app.

Testes do motor: `pip install -r requirements-dev.txt` e `python -m pytest tests`.

### Dados: Supabase, mock ou motor local

Por omissão a app lê as rotas do **Supabase**: chama diretamente a função SQL `rotas` (`POST {SUPABASE_URL}/rest/v1/rpc/rotas`) com a *publishable key*, por isso **não precisa de servidor nosso nem do PC ligado**. Configuração em `data/RoutesRepository.kt` (`AppConfig.BASE_URL`, `ROUTES_PATH`, `API_KEY`). A publishable key é pública por desenho: as tabelas têm RLS sem policies, só a função `rotas` (`security definer`) as lê.

- **O que tem:** rotas pré-calculadas, a 8 horas de partida (06:00 a 20:00, de 2 em 2 h), para 4 tipos de dia (segunda a quinta, sexta, sábado, domingo; a função escolhe pela data da pesquisa; feriados usam o tipo do dia da semana): cada cidade do catálogo → locais da Covilhã, e Covilhã → Covilhã. A função liga origem e destino ao local do catálogo mais próximo (até 15 km) e escolhe a primeira hora a seguir à pedida. Uma morada livre usa a estação ou paragem do catálogo mais próxima: o troço até lá não está nas rotas.
- **Criar a BD (uma vez):** no Supabase, *SQL Editor*, correr `backend/schema.sql` (tabelas `locais` e `rotas`, RLS e a função `rotas`).
- **Carregar os dados:** com `SUPABASE_URL` e `SUPABASE_SECRET_KEY` em `backend/.env` (ver abaixo), `python data-engine/src/export_db.py` calcula as rotas com o motor e recarrega as tabelas. A secret key dá acesso total à BD: nunca vai para o git nem para a app.
- **`backend/.env`** (ignorado pelo git): `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `SUPABASE_SECRET_KEY`.

Alternativas, em `data/RoutesRepository.kt`:

- **Mock local (sem rede):** `USE_MOCK = true` usa `assets/routes_mock.json`, gerado por `data-engine/src/export_mock.py` (mesmo formato de pares e horas, com traçados simplificados). Regenerar: `python src/export_mock.py` (depois de `bootstrap.py`).
- **Motor do Zé em direto** (também faz moradas livres): `BASE_URL = "http://localhost:8001"` e `ROUTES_PATH = "/rotas"` (no emulador `http://10.0.2.2:8001`; num telemóvel por USB `adb reverse tcp:8001 tcp:8001`), e arrancar o motor:

```
cd data-engine
python -m venv venv && venv\Scripts\activate   # Windows
pip install -r requirements.txt
python src/bootstrap.py          # descarrega os dados (1.ª vez demora, usa OCR)
python src/server.py --port 8001
```

O backend (`backend/`, `POST /rotas` em Express) lê da mesma BD, mas a app já não depende dele.

O motor só cobre a Covilhã e as estações dos comboios que a servem (Lisboa, Guarda, Castelo Branco, ...). A FlixBus não está incluída (o motor não tem horários dela) e os preços são estimativas não validadas.

### Compilar e instalar no telemóvel

Com o telemóvel por USB (depuração USB ligada): `gradle assembleDebug` na pasta `android/` e `adb install -r app/build/outputs/apk/debug/app-debug.apk` (o APK é ignorado pelo git).

### Logótipos das companhias

Os logótipos estão em `android/app/src/main/res/drawable/` (`company_rede_expressos.png`, `company_flixbus.png`, `company_cp.png`, `company_covilha_mobilidade.png`), mostrados em círculos. Sem um ficheiro, a app desenha um selo com as iniciais. São marcas registadas das respetivas companhias.

### Estado e pontos de integração

- **Mapas (Robalo):** feito com **MapLibre** + tiles vetoriais do **OpenFreeMap** (grátis, sem chave). Código em `android/app/src/main/java/com/covilhadesloca/map/`, estilo do mapa (fundo branco, estradas pretas) em `app/src/main/assets/map_style.json`.
  - **Início:** mapa em ecrã inteiro com o conteúdo do início num painel que se arrasta para cima (estilo Uber). "Chegar à Covilhã" mostra o país; "Dentro da Covilhã" mostra a cidade toda.
  - **Escolher no mapa:** pino fixo ao centro; o nome do local vem do catálogo (se estiver a < 120 m) ou do **Nominatim** (OSM, máx. 1 pedido/s).
  - **Mapa da rota em ecrã inteiro:** troços com cor por modo (a pé tracejado), paragens/transbordos e legenda.
  - **Paragens da Covilhã Mobilidade:** 203 paragens (16 linhas, cores oficiais) em `app/src/main/assets/covilha_stops.json`, geradas por `android/scripts/update_covilha_stops.py` a partir da mesma API que o motor do Zé usa (voltar a correr o script se a rede mudar). Aparecem no mapa em "Dentro da Covilhã" e no separador Paragens; tocar numa abre um painel com as linhas e "Ir para aqui" / "Partir daqui". Também entram na pesquisa por texto do planear. Tocar numa linha do painel desenha essa linha no mapa (cor oficial, só as paragens dela). O traçado segue as ruas quando a API o tem; nas linhas 25, 27, N1, N2 e 21A o traçado da API está incompleto e a linha liga as paragens pela ordem.
  - **Mini-mapa no detalhe da rota:** mapa fixo com o trajeto e legenda; tocar abre o ecrã inteiro.
  - **Paragens (separador):** mapa com os terminais e as paragens; tocar num terminal planeia a viagem.
  - Coordenadas da Central de Camionagem e da Estação CP corrigidas no `PlaceCatalog` (confirmadas no OpenStreetMap).
  - **Localização:** Fused Location Provider (ponto azul nos mapas + "Localização atual"). No emulador, definir a posição em *Extended controls → Location*.
  - **Trajeto pelas ruas** (`map/RouteGeometry.kt`): o motor só dá as paragens de cada troço, por isso o mapa troca o `path` por um que segue as ruas — autocarro urbano usa o traçado oficial da linha (Covilhã Mobilidade) entre a entrada e a saída; a pé e outros autocarros usam o routing do OpenStreetMap (OSRM em `routing.openstreetmap.de`, gratuito, uso moderado). Comboio fica como vem. Sem rede, fica a linha reta.
- **Autocomplete:** `PlaceCatalog.search` é um catálogo local; trocar por chamada à API.
- **Contrato:** não traz preço por troço nem número de paragens, por isso o detalhe da rota só mostra a duração de cada troço.
- As pesquisas recentes (até 8) ficam guardadas no telemóvel; só se guardam pesquisas com locais do catálogo.
- No Windows, o `pandas` 3.x pode ser bloqueado pelo "Controlo de Aplicações"; se acontecer, usar `pip install "pandas==2.3.3"` no `venv` do `data-engine`.
