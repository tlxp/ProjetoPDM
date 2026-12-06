"""Download e extração dos horários reais (hora a hora, por paragem) da rede
urbana da Covilhã Mobilidade.

A API JSON (`covilha_api.py`) dá-nos linhas, paragens e traçados, mas os
horários por paragem só existem nestes PDFs oficiais (um por linha, listados
em `covilha_api.get_schedule_pdfs()`).

Dos 16 PDFs, só 3 (`UNI.pdf`, `12.pdf`, `SERRA.pdf`) têm texto real extraível
— os outros ~13 são scans rasterizados (uma imagem por página, 0 caracteres).
Para esses, `parse_schedule_pdf` extrai a imagem embutida (com PyMuPDF, sem
re-renderizar a página) e corre OCR em português (Tesseract via
`pytesseract`) sobre ela. As posições dos tokens OCR (em pixels da imagem)
são convertidas de volta para o espaço de coordenadas do PDF (pontos), para
poderem alimentar o mesmo algoritmo de deteção de linhas/colunas usado no
caminho de texto real. Se o caminho de texto não encontrar tabela nenhuma
(algumas linhas têm só o logo/título como texto real e a tabela é uma
imagem à parte — confirmado em `11.pdf`), cai automaticamente para OCR
antes de desistir.

Cobertura real (testada em 2026-09-28, 16/16 PDFs): **16 de 16 linhas dão
dados válidos** (`UNI`, `10`, `11`, `12`, `20`, `21`, `22`, `24`, `25`, `26`,
`27`, `N1`, `N2`, `N3`, `21A`, `SERRA`) — nalgumas só se conseguiu um dos
dois sentidos (ida/volta). `SERRA.pdf` ("Serra Shuttle") tinha um formato
diferente das outras 15: sem códigos de calendário E/FE/A/U/S/DF (diz só
"TODOS OS DIAS") e com ida/volta lado a lado na mesma linha em vez de
tabelas separadas — não precisa de OCR (tem texto real), só de um segundo
algoritmo de deteção de tabela; ver `_build_side_by_side_schedules` e a
secção "Estrutura da tabela" abaixo.

Requisitos extra para o caminho de OCR (não cobertos por `pip install`):
- O binário do Tesseract instalado na máquina — Windows: `winget install
  --id UB-Mannheim.TesseractOCR -e`. Sem isto, `parse_schedule_pdf` levanta
  `PdfRequiresOCR` com uma mensagem a explicar como instalar.
- O modelo de português (`por.traineddata`) é descarregado automaticamente
  para `data/tessdata/` na primeira utilização (ver `_ensure_portuguese_tessdata`).

Estrutura da tabela (igual nos PDFs de texto e nos de imagem, exceto SERRA):

    - 1 ou 2 tabelas por página — a maioria das linhas tem ida+volta juntas
      numa tabela só (se for circular) ou tem 2 tabelas empilhadas na mesma
      página (ida em cima, volta em baixo, cada uma com o seu cabeçalho e
      colunas próprias — `_find_header_blocks` varre a página toda à procura
      de todos os blocos, não só o primeiro)
    - 2 linhas de cabeçalho antes da 1ª paragem de cada bloco:
        linha 1 = código de calendário por coluna (E/FE/A)
        linha 2 = tipo de dia por coluna (U=dias úteis, S=sábados, DF=domingos
                  e feriados) — combinados dão o rótulo da coluna, ex "E-U".
        As duas linhas podem ter contagens de colunas ligeiramente diferentes
        por erro de OCR — `_pair_header_cells` resolve isso por posição x,
        não por assumir que os dois lados têm o mesmo número de células.
    - por paragem: nome (pode vir com um ícone "▼" colado ou em token à
      parte, indicando "consultar nota de rodapé") + uma hora por coluna, ou
      "-" se essa viagem não passa ali
    - rodapé com a legenda dos códigos e notas — nunca é confundido com uma
      linha de paragem porque tem poucos tokens que parecem hora

    `SERRA.pdf` foge a este molde: só uma etiqueta de calendário para a
    página toda ("TODOS OS DIAS", sem colunas E/FE/A) e ida/volta lado a
    lado na mesma linha (ida à esquerda, volta à direita, separadas a meio
    da página) em vez de tabelas empilhadas. `_build_side_by_side_schedules`
    trata este caso: deteta o layout pela etiqueta "IDA"/"VOLTA" (ou
    "OUTBOUND"/"INBOUND") lado a lado numa linha, divide cada linha do corpo
    da tabela em dois pelo x a meio, e como não há cabeçalho por coluna para
    emparelhar, agrupa as posições x das horas em colunas por proximidade
    (`_cluster_column_x`) em vez de usar `_pair_header_cells`.
"""

from __future__ import annotations

import io
import os
import re
import shutil
import sys
from dataclasses import dataclass, field
from pathlib import Path

import pdfplumber
import requests

sys.path.insert(0, str(Path(__file__).resolve().parent))  # para achar covilha_api.py quando importado como sources.covilha_pdf_schedules

from covilha_api import HEADERS, get_schedule_pdfs

PDF_DIR = Path(__file__).parent.parent.parent / "data" / "covilha" / "pdfs"
TESSDATA_DIR = Path(__file__).parent.parent.parent / "data" / "tessdata"
PORTUGUESE_TESSDATA_URL = "https://github.com/tesseract-ocr/tessdata_fast/raw/main/por.traineddata"

TESSERACT_COMMON_PATHS = [
    r"C:\Program Files\Tesseract-OCR\tesseract.exe",
    r"C:\Program Files (x86)\Tesseract-OCR\tesseract.exe",
]

REQUEST_TIMEOUT = 30

# Tolerâncias ajustadas visualmente nos exemplos reais (UNI.pdf, 12.pdf para
# texto; 10.pdf para OCR): o espaçamento entre linhas da tabela é ~9-10pt,
# entre colunas ~18-22pt. OCR é um pouco menos preciso, por isso tem margem maior.
ROW_Y_TOLERANCE = 2.0
COLUMN_MATCH_TOLERANCE = 20.0
ROW_Y_TOLERANCE_OCR = 5.0
COLUMN_MATCH_TOLERANCE_OCR = 28.0
MIN_TOKENS_FOR_DATA_ROW = 2  # há linhas com só 2 viagens/dia (ex: 22, 24) — não pode ser mais alto
MIN_TOKENS_FOR_HEADER_ROW = 2

TIME_OR_DASH = re.compile(r"^▼?\d{1,2}:\d{2}(:\d{2})?$|^-$")
CALENDAR_CODE = re.compile(r"^(E|FE|A|U|S|DF|D)$")


class PdfRequiresOCR(Exception):
    """O PDF é uma imagem rasterizada e o OCR não pôde correr (ex: Tesseract
    não está instalado nesta máquina, ou não se encontrou nenhuma imagem
    embutida). Ver a mensagem da exceção para instruções."""


@dataclass
class LineSchedule:
    line_id: str
    line_name_short: str
    direction: str = ""  # "Ida"/"Volta"/"Outbound"/"Inbound" quando detetável, senão ""
    day_type_headers: list[str] = field(default_factory=list)
    stops: list[str] = field(default_factory=list)
    # times[stop_index][trip_index] = "HH:MM" ou None (sem serviço)
    times: list[list[str | None]] = field(default_factory=list)
    source: str = "texto"  # "texto" ou "ocr" — para se saber o quão fiável é


def download_schedule_pdf(url: str, line_name_short: str) -> Path:
    """Descarrega o PDF de horário de uma linha para data/covilha/pdfs/."""
    PDF_DIR.mkdir(parents=True, exist_ok=True)
    destination = PDF_DIR / f"{line_name_short}.pdf"
    response = requests.get(url, headers=HEADERS, timeout=REQUEST_TIMEOUT)
    response.raise_for_status()
    destination.write_bytes(response.content)
    return destination


def download_all_schedule_pdfs() -> list[Path]:
    """Descarrega os PDFs de todas as linhas listadas pela API de horários."""
    paths = []
    for schedule in get_schedule_pdfs():
        path = download_schedule_pdf(schedule["fileName"], schedule["nameShort"])
        paths.append(path)
    return paths


def is_text_based(pdf_path: Path) -> bool:
    """True se o PDF tiver texto real extraível (em vez de precisar de OCR)."""
    with pdfplumber.open(pdf_path) as pdf:
        return len(pdf.pages[0].chars) > 0


def _find_tesseract_binary() -> str:
    found = shutil.which("tesseract")
    if found:
        return found
    for path in TESSERACT_COMMON_PATHS:
        if Path(path).exists():
            return path
    raise PdfRequiresOCR(
        "Tesseract não encontrado nesta máquina. Instalar com "
        "`winget install --id UB-Mannheim.TesseractOCR -e` (Windows) e tentar de novo."
    )


def _ensure_portuguese_tessdata() -> Path:
    TESSDATA_DIR.mkdir(parents=True, exist_ok=True)
    destination = TESSDATA_DIR / "por.traineddata"
    if not destination.exists():
        response = requests.get(PORTUGUESE_TESSDATA_URL, timeout=REQUEST_TIMEOUT * 2)
        response.raise_for_status()
        destination.write_bytes(response.content)
    return destination


def _configure_tesseract() -> None:
    import pytesseract

    pytesseract.pytesseract.tesseract_cmd = _find_tesseract_binary()
    _ensure_portuguese_tessdata()
    os.environ["TESSDATA_PREFIX"] = str(TESSDATA_DIR)


def _clean_ocr_token(text: str) -> str:
    """Corrige ruído comum do OCR: traços "—"/"–" em vez de "-", pontuação a
    mais colada a uma hora reconhecida (ex: "11:27." -> "11:27")."""
    text = text.strip().replace("—", "-").replace("–", "-")
    match = re.match(r"(▼?\d{1,2}:\d{2})", text)
    if match:
        return match.group(1)
    if re.fullmatch(r"-+[.,]?", text):
        return "-"
    return text


def _extract_words_via_ocr(pdf_path: Path) -> list[dict]:
    """Extrai a imagem embutida do PDF (sem re-renderizar a página) e corre
    OCR em português sobre ela, devolvendo tokens no mesmo formato
    {"text", "x0", "top"} que `_group_words_into_rows` espera — as
    coordenadas (em pixels da imagem) são convertidas para pontos do PDF
    usando o retângulo de colocação da imagem na página."""
    import fitz
    import pytesseract
    from PIL import Image
    from pytesseract import Output

    with pdfplumber.open(pdf_path) as pdf:
        page_images = pdf.pages[0].images
        if not page_images:
            raise PdfRequiresOCR(f"{pdf_path.name} não tem nenhuma imagem embutida para fazer OCR")
        placement = max(page_images, key=lambda im: im["width"] * im["height"])

    doc = fitz.open(pdf_path)
    fitz_images = doc[0].get_images(full=True)
    if not fitz_images:
        raise PdfRequiresOCR(f"{pdf_path.name} não tem nenhuma imagem embutida para fazer OCR")
    xref = fitz_images[0][0]
    raw = doc.extract_image(xref)
    doc.close()

    image = Image.open(io.BytesIO(raw["image"])).convert("L")
    # 3x upscaling + --psm 6 ("bloco uniforme de texto") melhora muito a
    # deteção dos códigos de calendário no cabeçalho (letra pequena) — o modo
    # de segmentação automático (psm 3, omisso) falha grande parte de uma
    # tabela larga e esparsa como esta (testado e confirmado nas linhas 10 e
    # 20: psm 3 perdia ~80% do cabeçalho, psm 6 apanha quase tudo).
    image = image.resize((image.width * 3, image.height * 3), Image.LANCZOS)
    scale_x = placement["width"] / image.width
    scale_y = placement["height"] / image.height

    _configure_tesseract()
    data = pytesseract.image_to_data(image, lang="por", config="--psm 6", output_type=Output.DICT)

    words: list[dict] = []
    for i, text in enumerate(data["text"]):
        cleaned = _clean_ocr_token(text)
        if not cleaned:
            continue
        words.append(
            {
                "text": cleaned,
                "x0": placement["x0"] + data["left"][i] * scale_x,
                "top": placement["top"] + data["top"][i] * scale_y,
            }
        )
    return words


def _group_words_into_rows(words: list[dict], y_tolerance: float) -> list[list[dict]]:
    """Agrupa palavras (com posição x0/top) em linhas da tabela, por
    proximidade vertical — nem pdfplumber nem o OCR sabem por si só quais
    palavras pertencem à mesma linha visual."""
    rows: list[list[dict]] = []
    for word in sorted(words, key=lambda w: (w["top"], w["x0"])):
        if rows and abs(rows[-1][0]["top"] - word["top"]) <= y_tolerance:
            rows[-1].append(word)
        else:
            rows.append([word])
    for row in rows:
        row.sort(key=lambda w: w["x0"])
    return rows


def _clean_time(text: str) -> str | None:
    text = text.lstrip("▼")
    return None if text == "-" else text


DIRECTION_KEYWORDS = ["IDA E VOLTA", "IDA", "VOLTA", "OUTBOUND", "INBOUND"]


def _guess_direction(rows: list[list[dict]], header_index: int) -> str:
    """Procura primeiro uma direcao especifica da tabela.
    'IDA E VOLTA' so e utilizado como alternativa quando nao
    existe uma etiqueta especifica de IDA ou VOLTA."""
    relevant_rows = rows[max(0, header_index - 2): header_index + 2]

    texts = [
        " ".join(w["text"] for w in row).upper()
        for row in relevant_rows
    ]

    # Primeiro procurar direcoes especificas.
    for text in texts:
        text = text.replace("IDA E VOLTA", "")

        for keyword in ["IDA", "VOLTA", "OUTBOUND", "INBOUND"]:
            if keyword in text:
                return keyword.title()

    # Se nao existir uma direcao especifica, usar a geral.
    for text in texts:
        if "IDA E VOLTA" in text:
            return "Ida E Volta"

    return ""


def _pair_header_cells(
    code_cells: list[dict], day_type_cells: list[dict], column_tolerance: float
) -> tuple[list[float], list[str]]:
    """Combina a linha de códigos de calendário (E/FE/A) com a linha de tipo
    de dia (U/S/DF) coluna a coluna, por posição x — sem assumir que o OCR
    detetou o mesmo número de células nas duas linhas (na prática falha por
    1-3 células de vez em quando, tipicamente na linha dos códigos que tem
    letra mais pequena; confirmado na linha 27: 24 códigos vs 27 tipos de dia,
    quando a tabela tem mesmo 27 colunas). A linha com mais células é usada
    como âncora das posições das colunas; a outra é emparelhada pela célula
    mais próxima, com "?" quando não há nenhuma dentro da tolerância."""
    if len(code_cells) >= len(day_type_cells):
        anchor, other, code_is_anchor = code_cells, day_type_cells, True
    else:
        anchor, other, code_is_anchor = day_type_cells, code_cells, False

    column_x = [w["x0"] for w in anchor]
    headers: list[str] = []
    for w in anchor:
        match = min(other, key=lambda o: abs(o["x0"] - w["x0"]), default=None) if other else None
        matched_text = match["text"] if match and abs(match["x0"] - w["x0"]) <= column_tolerance else "?"
        headers.append(f"{w['text']}-{matched_text}" if code_is_anchor else f"{matched_text}-{w['text']}")

    return column_x, headers


def _find_header_blocks(
    rows: list[list[dict]], column_tolerance: float
) -> list[tuple[int, int, list[float], list[str], str]]:
    """Varre todas as linhas à procura de blocos "cabeçalho (2 linhas) +
    corpo (N linhas de paragem)". Algumas linhas da rede urbana têm DUAS
    tabelas na mesma página (ida em cima, volta em baixo, cada uma com o seu
    próprio cabeçalho e colunas) — por isso não basta encontrar o primeiro
    bloco, é preciso continuar a varrer depois dele.

    Devolve uma lista de (body_start_index, body_end_index, column_x,
    day_type_headers, direction) — um tuplo por bloco encontrado.
    """
    blocks: list[tuple[int, int, list[float], list[str], str]] = []
    i = 0
    header_rows: list[tuple[int, list[dict]]] = []

    while i < len(rows):
        tokens = [w["text"] for w in rows[i]]
        data_like = sum(1 for t in tokens if TIME_OR_DASH.match(t))
        code_like = sum(1 for t in tokens if CALENDAR_CODE.match(t))

        if data_like >= MIN_TOKENS_FOR_DATA_ROW and len(header_rows) >= 2:
            header_index, code_row = header_rows[-2]
            _, day_type_row = header_rows[-1]
            code_cells = [w for w in code_row if CALENDAR_CODE.match(w["text"])]
            day_type_cells = [w for w in day_type_row if CALENDAR_CODE.match(w["text"])]

            if code_cells and day_type_cells:
                column_x, day_type_headers = _pair_header_cells(code_cells, day_type_cells, column_tolerance)
                direction = _guess_direction(rows, header_index)

                body_start = i
                body_end = i
                while body_end < len(rows):
                    row_data_like = sum(1 for w in rows[body_end] if TIME_OR_DASH.match(w["text"]))
                    if row_data_like < MIN_TOKENS_FOR_DATA_ROW:
                        break
                    body_end += 1

                blocks.append((body_start, body_end, column_x, day_type_headers, direction))
                header_rows = []
                i = body_end
                continue

            header_rows = []  # cabeçalho não deu para emparelhar — não repetir tentativa infinita nas próximas linhas de dados

        if code_like >= MIN_TOKENS_FOR_HEADER_ROW:
            header_rows.append((i, rows[i]))
        elif data_like < MIN_TOKENS_FOR_DATA_ROW:
            header_rows = []  # linha "normal" (título/rodapé) — não é cabeçalho nem corpo, reinicia
        i += 1

    return blocks


def _extract_stop_row(row: list[dict], column_x: list[float], column_tolerance: float) -> tuple[str, list[str | None]] | None:
    """Extrai (nome da paragem, horas por coluna) de uma linha da tabela já
    agrupada — devolve None para linhas de ruído sem nome de paragem (ex:
    artefacto de OCR sem paragem associada). Usado tanto pelas tabelas
    "normais" (`_build_schedules_from_words`) como pelo layout lado-a-lado
    (`_build_side_by_side_schedules`)."""
    data_words = [w for w in row if TIME_OR_DASH.match(w["text"])]
    label_words = [w for w in row if not TIME_OR_DASH.match(w["text"]) and not re.fullmatch(r"[▼|.\-]+", w["text"])]
    stop_name = " ".join(w["text"] for w in label_words).strip()
    if not stop_name:
        return None

    row_times: list[str | None] = [None] * len(column_x)
    for word in data_words:
        nearest = min(range(len(column_x)), key=lambda i: abs(column_x[i] - word["x0"]))
        if abs(column_x[nearest] - word["x0"]) <= column_tolerance:
            row_times[nearest] = _clean_time(word["text"])
    return stop_name, row_times


SIDE_BY_SIDE_LEFT_LABELS = {"IDA", "OUTBOUND"}
SIDE_BY_SIDE_RIGHT_LABELS = {"VOLTA", "INBOUND"}
SIDE_BY_SIDE_DAY_TYPE_LABEL = "Todos os dias"


def _find_side_by_side_header(rows: list[list[dict]]) -> tuple[int, float] | None:
    """Procura uma linha com uma etiqueta de sentido à esquerda (IDA/OUTBOUND)
    e outra à direita (VOLTA/INBOUND) — marca o layout "ida e volta lado a
    lado na mesma linha" em vez de tabelas separadas (confirmado só em
    SERRA.pdf, "Serra Shuttle": é a única linha sem códigos de calendário
    E/FE/A — o cabeçalho diz só "TODOS OS DIAS" — por isso não é reconhecida
    por `_find_header_blocks`). Devolve (índice da 1ª linha do corpo da
    tabela, coordenada x a partir da qual os tokens pertencem ao bloco da
    direita) ou None se nenhuma linha tiver este par de etiquetas."""
    all_labels = SIDE_BY_SIDE_LEFT_LABELS | SIDE_BY_SIDE_RIGHT_LABELS
    for i, row in enumerate(rows):
        left = next((w for w in row if w["text"].upper() in SIDE_BY_SIDE_LEFT_LABELS), None)
        right = next((w for w in row if w["text"].upper() in SIDE_BY_SIDE_RIGHT_LABELS), None)
        if left and right and left["x0"] < right["x0"]:
            body_start = i + 1
            while body_start < len(rows) and any(w["text"].upper() in all_labels for w in rows[body_start]):
                body_start += 1  # ainda a 2ª linha de cabeçalho (ex: OUTBOUND/INBOUND por baixo de IDA/VOLTA)
            return body_start, right["x0"] - 10.0
    return None


def _cluster_column_x(rows: list[list[dict]], tolerance: float) -> list[float]:
    """Agrupa as posições x0 dos tokens de hora/traço em colunas, por
    proximidade — usado no layout lado-a-lado onde não há linha de
    cabeçalho por coluna (códigos de calendário) para emparelhar como faz
    `_pair_header_cells`; aqui as próprias posições das horas nas linhas de
    corpo são a única pista de onde ficam as colunas."""
    xs = sorted(w["x0"] for row in rows for w in row if TIME_OR_DASH.match(w["text"]))
    columns: list[list[float]] = []
    for x in xs:
        if columns and x - columns[-1][-1] <= tolerance:
            columns[-1].append(x)
        else:
            columns.append([x])
    return [sum(c) / len(c) for c in columns]


def _build_side_by_side_schedules(
    pdf_path: Path, rows: list[list[dict]], column_tolerance: float, source: str
) -> list[LineSchedule] | None:
    """Trata o layout em que ida e volta vêm lado a lado na mesma linha da
    tabela (ver `_find_side_by_side_header`), em vez de duas tabelas
    separadas. Devolve None se a página não tiver este layout, para o
    chamador poder desistir com o erro habitual."""
    header = _find_side_by_side_header(rows)
    if header is None:
        return None
    body_start, split_x = header

    body_rows: list[list[dict]] = []
    for row in rows[body_start:]:
        if not any(TIME_OR_DASH.match(w["text"]) for w in row):
            break  # fim da tabela (rodapé/logo, ex: "covilhã mobilidade" ou legenda)
        body_rows.append(row)

    schedules: list[LineSchedule] = []
    for side_rows, direction in (
        ([[w for w in row if w["x0"] < split_x] for row in body_rows], "Ida"),
        ([[w for w in row if w["x0"] >= split_x] for row in body_rows], "Volta"),
    ):
        column_x = _cluster_column_x(side_rows, column_tolerance)
        stops: list[str] = []
        times: list[list[str | None]] = []
        for row in side_rows:
            extracted = _extract_stop_row(row, column_x, column_tolerance)
            if extracted is None:
                continue
            stop_name, row_times = extracted
            stops.append(stop_name)
            times.append(row_times)

        schedules.append(
            LineSchedule(
                line_id=pdf_path.stem,
                line_name_short=pdf_path.stem,
                direction=direction,
                day_type_headers=[SIDE_BY_SIDE_DAY_TYPE_LABEL] * len(column_x),
                stops=stops,
                times=times,
                source=source,
            )
        )

    return schedules


def _build_schedules_from_words(
    pdf_path: Path, words: list[dict], y_tolerance: float, column_tolerance: float, source: str
) -> list[LineSchedule]:
    """Lógica partilhada pelos dois caminhos (texto real / OCR): agrupa
    tokens em linhas e extrai um LineSchedule por bloco de tabela encontrado
    (normalmente 1, mas 2 nas linhas em que a ida e a volta vêm em tabelas
    separadas na mesma página, ou em que vêm lado a lado — ver
    `_build_side_by_side_schedules`)."""
    rows = _group_words_into_rows(words, y_tolerance)
    blocks = _find_header_blocks(rows, column_tolerance)

    if not blocks:
        side_by_side = _build_side_by_side_schedules(pdf_path, rows, column_tolerance, source)
        if side_by_side is not None:
            return side_by_side
        raise ValueError(f"não consegui localizar nenhuma tabela em {pdf_path.name} ({source}) — layout inesperado")

    schedules: list[LineSchedule] = []
    for body_start, body_end, column_x, day_type_headers, direction in blocks:
        stops: list[str] = []
        times: list[list[str | None]] = []

        for row in rows[body_start:body_end]:
            extracted = _extract_stop_row(row, column_x, column_tolerance)
            if extracted is None:
                continue
            stop_name, row_times = extracted
            stops.append(stop_name)
            times.append(row_times)

        schedules.append(
            LineSchedule(
                line_id=pdf_path.stem,
                line_name_short=pdf_path.stem,
                direction=direction,
                day_type_headers=day_type_headers,
                stops=stops,
                times=times,
                source=source,
            )
        )

    return schedules


def _guess_direction_from_full_page(pdf_path: Path) -> str:
    """Procura a direcao no OCR da pagina completa, como alternativa."""
    import re
    import fitz
    import pytesseract
    from PIL import Image
    from io import BytesIO

    doc = fitz.open(pdf_path)
    try:
        pix = doc[0].get_pixmap(matrix=fitz.Matrix(3, 3), alpha=False)
        image = Image.open(BytesIO(pix.tobytes("png")))
    finally:
        doc.close()

    text = pytesseract.image_to_string(
        image, lang="por", config="--psm 6"
    ).upper()

    for line in text.splitlines():
        line = " ".join(line.split())

        # Ignorar titulos genericos que mencionam as duas direcoes.
        if re.search(r"\bIDA\b", line) and re.search(r"\bVOLTA\b", line):
            continue

        for keyword, direction in [
            ("VOLTA", "Volta"),
            ("IDA", "Ida"),
            ("OUTBOUND", "Outbound"),
            ("INBOUND", "Inbound"),
        ]:
            if re.search(rf"\b{keyword}\b", line):
                return direction

    return ""


def parse_schedule_pdf(pdf_path: Path) -> list[LineSchedule]:
    """Extrai a(s) tabela(s) de horário de um PDF — usa texto real quando
    existe, e OCR (Tesseract) quando o PDF é uma imagem. Devolve uma lista
    porque algumas linhas têm duas tabelas na mesma página (ida + volta
    separadas, ver `_find_header_blocks`); a maioria devolve só 1 item.

    Levanta `PdfRequiresOCR` se for preciso OCR mas o Tesseract não estiver
    instalado (ou não se encontrar nenhuma imagem no PDF), ou `ValueError`
    se o layout não corresponder ao esperado (nesse caso essa linha precisa
    de ser inspecionada à parte antes de se ajustar o parser — ver docstring
    do módulo).
    """
    if is_text_based(pdf_path):
        with pdfplumber.open(pdf_path) as pdf:
            words = pdf.pages[0].extract_words(use_text_flow=False, keep_blank_chars=False)
        try:
            schedules = _build_schedules_from_words(pdf_path, words, ROW_Y_TOLERANCE, COLUMN_MATCH_TOLERANCE, source="texto")
            # 11.pdf: o título ("IDA E VOLTA | DIAS ÚTEIS") é texto real e engana
            # o detetor de cabeçalhos, que devolve blocos sem paragens — nesse
            # caso a tabela é uma imagem e é preciso OCR.
            if any(s.stops and s.day_type_headers for s in schedules):
                return [s for s in schedules if s.stops and s.day_type_headers]
        except ValueError:
            # Algumas linhas têm texto real só na decoração (logo/título/rodapé)
            # e a tabela em si é uma imagem à parte (confirmado em 11.pdf,
            # SERRA.pdf) — nesse caso `is_text_based` engana-se, e tentar OCR
            # é o próximo passo razoável antes de desistir.
            pass

    words = _extract_words_via_ocr(pdf_path)
    schedules = _build_schedules_from_words(
        pdf_path, words, ROW_Y_TOLERANCE_OCR,
        COLUMN_MATCH_TOLERANCE_OCR, source="ocr"
    )

    # Segunda tentativa apenas para PDFs com uma unica tabela sem direcao.
    if len(schedules) == 1 and not schedules[0].direction:
        direction = _guess_direction_from_full_page(pdf_path)
        if direction:
            schedules[0].direction = direction

    return schedules


SCHEDULES_CACHE = PDF_DIR.parent / "schedules.json"


def load_all_schedules(force_refresh: bool = False) -> dict[str, list[LineSchedule]]:
    """Horários de todas as linhas, {nameShort: [LineSchedule, ...]}.

    O OCR demora ~15 s por PDF, por isso o resultado fica em cache em
    data/covilha/schedules.json. Linhas cujo PDF não se consegue ler ficam
    com lista vazia (e são ignoradas pelo motor de rotas).
    """
    import json
    from dataclasses import asdict

    if SCHEDULES_CACHE.exists() and not force_refresh:
        raw = json.loads(SCHEDULES_CACHE.read_text(encoding="utf-8"))
        return {line: [LineSchedule(**item) for item in items] for line, items in raw.items()}

    result: dict[str, list[LineSchedule]] = {}
    for schedule in get_schedule_pdfs():
        line = schedule["nameShort"]
        path = PDF_DIR / f"{line}.pdf"
        if not path.exists():
            path = download_schedule_pdf(schedule["fileName"], line)
        try:
            result[line] = parse_schedule_pdf(path)
        except (ValueError, PdfRequiresOCR):
            result[line] = []

    SCHEDULES_CACHE.write_text(
        json.dumps({k: [asdict(s) for s in v] for k, v in result.items()}, ensure_ascii=False),
        encoding="utf-8",
    )
    return result


if __name__ == "__main__":
    paths = download_all_schedule_pdfs()
    print(f"{len(paths)} horários (PDF) descarregados para {PDF_DIR}\n")

    for path in paths:
        try:
            schedules = parse_schedule_pdf(path)
            for s in schedules:
                label = f" ({s.direction})" if s.direction else ""
                print(f"{path.stem:6} {s.source.upper():6}{label:10} — {len(s.stops)} paragens x {len(s.day_type_headers)} viagens")
        except (ValueError, PdfRequiresOCR) as exc:
            print(f"{path.stem:6} FALHOU — {exc}")
