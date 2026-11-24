"""Scraper Rede Expressos — para cada destino na lista `stops.json`, preenche
origem+destino+data em https://rede-expressos.pt/pt/horarios-bilhetes, pesquisa,
dump do texto bruto dos cards, parse offline para `IntercityDeparture`.

Autocomplete do site NÃO filtra por origem (confirmado 2026-10-27). Por isso
iteramos a lista toda; pares sem viagens ficam marcados e saltados em runs
seguintes. Grava `data/intercity/rede_expressos.json` com registos no formato
`IntercityDeparture` (ver intercity_scraper.py).

Reusa o padrão de browser de ocuparlugar/bot.py (nodriver + Chrome real),
copiado por o ocuparlugar estar fora deste projeto.

Uso:
    python src/sources/rede_expressos_scraper.py \\
        --origin "Covilhã" [--date 2026-11-04] [--limit 10] [--resume]

Progresso incremental: cada par (origin, dest, date) é guardado assim que
termina em `data/intercity/rede_expressos.json` + estado em `_state.json`.
Reiniciar com `--resume` salta pares já processados.
"""
from __future__ import annotations

import argparse
import asyncio
import datetime as dt
import json
import re
import sys
import unicodedata
from dataclasses import asdict, dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CACHE_DIR = ROOT / "data" / "intercity"
CACHE_FILE = CACHE_DIR / "rede_expressos.json"
STATE_FILE = CACHE_DIR / "_rede_expressos_state.json"
RAW_DIR = CACHE_DIR / "raw"
PROFILE = CACHE_DIR / ".cf_profile"

RE_URL_HORARIOS = "https://rede-expressos.pt/pt/horarios-bilhetes"
CF_MARKERS = ("just a moment", "cf-chl-", "challenges.cloudflare.com", "cf-browser-verification")

DEFAULT_STOPS_FILE = Path(r"D:/Codigo/ocuparlugar/ocuparlugar/stops.json")


# ---------- model ----------

@dataclass
class ScrapedDeparture:
    operator: str
    origin: str
    destination: str
    date: str
    departure_time: str
    arrival_time: str
    duration_minutes: int | None
    distance_km: int | None
    price_euros: float | None
    direct: bool
    transfers: int


# ---------- browser helpers (padrão ocuparlugar/bot.py, adaptado) ----------

def _val(r):
    return getattr(r, "value", r)


async def _js(tab, expr: str):
    """Nodriver 0.50 devolve None para resultados tipo object em
    `return_by_value=True` (dados ficam em `deep_serialized_value`). Contornamos
    com JSON.stringify no JS + json.loads em Python — vale para primitivos e
    estruturas e evita qualquer surpresa entre versões."""
    wrapped = f"JSON.stringify(({expr}) ?? null)"
    s = _val(await tab.evaluate(wrapped, return_by_value=True))
    if s is None:
        return None
    try:
        return json.loads(s)
    except (json.JSONDecodeError, TypeError):
        return s


async def wait_cf(tab, max_s: float = 120.0) -> None:
    for _ in range(int(max_s)):
        html = ((await tab.get_content()) or "").lower()
        if not any(m in html for m in CF_MARKERS):
            return
        await tab.sleep(1.0)
    print("[!] Cloudflare não libertou — a continuar", file=sys.stderr)


COOKIE_LABELS = (
    "aceitar todos", "aceitar tudo", "aceitar cookies", "aceitar",
    "concordo", "permitir todos", "ok, aceitar",
    "accept all", "accept cookies", "accept", "agree", "i agree",
    "got it", "allow all",
)
COOKIE_SELECTORS = (
    "#onetrust-accept-btn-handler",
    "#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll",
    "#CybotCookiebotDialogBodyButtonAccept",
    "button#didomi-notice-agree-button",
    ".cc-btn.cc-accept-all",
    ".cc-btn.cc-dismiss",
    "button[aria-label*='aceitar' i]",
    "button[aria-label*='accept' i]",
    "button[data-testid*='accept' i]",
    "button[data-cky-tag='accept-button']",
)


async def install_cookie_watcher(tab) -> None:
    await _js(tab, f"""
    (() => {{
      if (window.__ocup_cw) return;
      window.__ocup_cw = true;
      const sels = {json.dumps(COOKIE_SELECTORS)};
      const labels = {json.dumps(COOKIE_LABELS)};
      const visible = el => {{
        if (!el) return false;
        const r = el.getBoundingClientRect();
        if (r.width <= 0 || r.height <= 0) return false;
        const s = getComputedStyle(el);
        return s.visibility !== 'hidden' && s.display !== 'none' && s.pointerEvents !== 'none';
      }};
      const dismiss = () => {{
        const docs = [document];
        for (const f of document.querySelectorAll('iframe')) {{
          try {{ if (f.contentDocument) docs.push(f.contentDocument); }} catch (e) {{}}
        }}
        for (const d of docs) {{
          for (const sel of sels) {{
            const el = d.querySelector(sel);
            if (visible(el)) {{ el.click(); return; }}
          }}
          for (const b of d.querySelectorAll('button, a, [role="button"]')) {{
            const t = (b.innerText || b.textContent || '').trim().toLowerCase();
            if (!t || t.length > 60) continue;
            if (!labels.some(l => t === l || t.startsWith(l) || t.includes(l))) continue;
            if (visible(b)) {{ b.click(); return; }}
          }}
        }}
      }};
      setInterval(dismiss, 400);
      try {{ new MutationObserver(dismiss).observe(document.documentElement, {{childList: true, subtree: true}}); }} catch (e) {{}}
      dismiss();
    }})();
    """)
    return None


async def click_by_id(tab, sel: str, timeout_s: float = 15.0) -> None:
    for _ in range(int(timeout_s * 2)):
        hit = await _js(tab, f"""(() => {{
          const el = document.querySelector({json.dumps(sel)});
          if (!el) return false;
          const r = el.getBoundingClientRect();
          if (r.width <= 0 || r.height <= 0) return false;
          el.scrollIntoView({{block:'center'}});
          el.click();
          return true;
        }})()""")
        if hit:
            return
        await tab.sleep(0.5)
    raise RuntimeError(f"click_by_id: {sel} não apareceu")


async def _set_input_value(tab, selector: str, value: str) -> None:
    """Define o valor via native setter + dispatch de input/change — padrão
    React/MUI. `send_keys` do nodriver 0.50 não dispara MUI Autocomplete de
    forma fiável. O keydown ArrowDown força o dropdown a abrir para o filter
    popup aplicar o highlight da opção certa."""
    el = await tab.select(selector)
    await el.click()
    await tab.sleep(0.15)
    await _js(tab, f"""(() => {{
      const i = document.querySelector({json.dumps(selector)});
      if (!i) return;
      i.removeAttribute('readonly');
      i.focus();
      const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
      setter.call(i, {json.dumps(value)});
      i.dispatchEvent(new Event('input', {{bubbles: true}}));
      i.dispatchEvent(new Event('change', {{bubbles: true}}));
      i.dispatchEvent(new KeyboardEvent('keydown', {{bubbles: true, key: 'ArrowDown'}}));
    }})()""")


_OPT_SEL = '[role="option"], .MuiAutocomplete-option, ul[role="listbox"] li'


async def pick_autocomplete(tab, selector: str, value: str) -> str:
    """Preenche o campo, espera as opções, clica na que bate (match case/accent
    insensitive). Também tenta a interseção por 'contém X e X contém' — alguns
    stops têm sufixos como '(Oriente)' que falham startsWith/includes directo."""
    last_nomatch: list[str] = []
    for attempt in range(3):
        await _set_input_value(tab, selector, value)
        for _ in range(20):
            await tab.sleep(0.3)
            result = await _js(tab, f"""(() => {{
              const fold = s => s.normalize('NFKD').replace(/[\\u0300-\\u036f]/g, '').toLowerCase();
              const want = fold({json.dumps(value)});
              const opts = Array.from(document.querySelectorAll({json.dumps(_OPT_SEL)}));
              if (!opts.length) return null;
              const texts = opts.map(o => (o.innerText||'').trim());
              const folded = texts.map(fold);
              let i = folded.findIndex(t => t === want);
              if (i < 0) i = folded.findIndex(t => t.startsWith(want));
              if (i < 0) i = folded.findIndex(t => t.includes(want));
              // último recurso: se só há 1 opção visível, ela é o match (o filter MUI já reduziu)
              if (i < 0 && opts.length === 1) i = 0;
              // ou se `want` está contido em qualquer palavra do texto (sufixos tipo '(Oriente)')
              if (i < 0) {{
                i = folded.findIndex(t => t.split(/[\\s(),/-]+/).some(w => w === want || w.startsWith(want)));
              }}
              if (i < 0) return {{nomatch: texts.slice(0, 15)}};
              opts[i].click();
              return {{picked: texts[i]}};
            }})()""")
            if isinstance(result, dict) and result.get("picked"):
                return result["picked"]
            if isinstance(result, dict) and "nomatch" in result:
                last_nomatch = result["nomatch"]
                break
        await tab.sleep(0.8)
    raise RuntimeError(f"autocomplete '{selector}' sem match para {value!r} (viu: {last_nomatch})")


PT_DOW = ["Seg", "Ter", "Qua", "Qui", "Sex", "Sab", "Dom"]


def _fmt_pt_date(iso: str) -> str:
    y, m, d = (int(x) for x in iso.split("-"))
    return f"{PT_DOW[dt.date(y, m, d).weekday()]}, {d:02d}-{m:02d}-{y}"


async def set_date(tab, iso: str) -> None:
    """Driver do react-dates — abre o picker, navega para o mês certo (também
    para TRÁS se o picker abrir num mês à frente), clica no dia. Se já está
    com o valor pretendido, não faz nada. No fail, dumpa os dias que viu."""
    y, m, d = (int(x) for x in iso.split("-"))
    target = dt.date(y, m, d)
    today = dt.date.today()
    if target < today:
        raise RuntimeError(f"set_date: {iso} está no passado")

    # skip se o input já tem a data pretendida
    want_pt = _fmt_pt_date(iso)
    want_pt_dot = want_pt.replace("-", "/")   # fallback — alguns builds mostram com /
    cur = await _js(tab, 'document.querySelector("input#departureDatePicker")?.value || ""') or ""
    if cur.replace(" ", "").lower() in (want_pt.replace(" ", "").lower(), want_pt_dot.replace(" ", "").lower()):
        return

    # fechar qualquer dropdown ainda aberto (origem/destino) para o click do
    # picker não ir parar a um option
    await _js(tab, """(() => {
      document.activeElement && document.activeElement.blur && document.activeElement.blur();
      document.body.click();
    })()""")
    await tab.sleep(0.3)

    await _js(tab, """(() => {
      const i = document.querySelector('input#departureDatePicker');
      if (i) i.removeAttribute('readonly');
    })()""")
    # click real (CDP) — react-dates reage a eventos de rato, não a .click() JS
    try:
        el = await tab.select("input#departureDatePicker")
        await el.click()
    except Exception:
        await _js(tab, """(() => {
          const i = document.querySelector('input#departureDatePicker');
          if (!i) return;
          i.focus();
          const r = i.getBoundingClientRect();
          const o = {bubbles:true, cancelable:true, view:window, clientX:r.left+5, clientY:r.top+5, button:0};
          i.dispatchEvent(new MouseEvent('mousedown', o));
          i.dispatchEvent(new MouseEvent('mouseup', o));
          i.dispatchEvent(new MouseEvent('click', o));
        })()""")
    await tab.sleep(0.6)
    # confirmar que o picker abriu — senão tentar outra vez com focus-input
    for _ in range(6):
        opened = await _js(tab, """(() => !!document.querySelector('td[class*="CalendarDay"]'))()""")
        if opened:
            break
        try:
            el = await tab.select("input#departureDatePicker")
            await el.click()
        except Exception:
            pass
        await tab.sleep(0.5)

    # tentar navegar até o mês certo — para a frente OU para trás
    for _ in range(24):
        info = await _js(tab, f"""(() => {{
          const target_y = {y}, target_m = {m};
          const caption = document.querySelector('.CalendarMonth_caption, [class*="CalendarMonth_caption"]');
          const txt = caption ? (caption.innerText || '').trim() : '';
          // 'Outubro 2026' / 'October 2026' — month index pt + en
          const names_pt = ['janeiro','fevereiro','março','abril','maio','junho','julho','agosto','setembro','outubro','novembro','dezembro'];
          const names_en = ['january','february','march','april','may','june','july','august','september','october','november','december'];
          const low = txt.toLowerCase();
          let cur_m = -1, cur_y = -1;
          for (let i = 0; i < 12; i++) {{
            if (low.includes(names_pt[i]) || low.includes(names_en[i])) {{ cur_m = i + 1; break; }}
          }}
          const ym = txt.match(/(\\d{{4}})/);
          if (ym) cur_y = parseInt(ym[1], 10);
          return {{caption: txt, cur_m, cur_y, target_y, target_m}};
        }})()""")
        if not isinstance(info, dict):
            break
        cm = info.get("cur_m", -1)
        cy = info.get("cur_y", -1)
        if cm == m and cy == y:
            break
        diff = (y * 12 + m) - (cy * 12 + cm) if cm > 0 and cy > 0 else 1
        if diff == 0:
            break
        direction = "next" if diff > 0 else "prev"
        clicked = await _js(tab, f"""(() => {{
          const want_next = {('true' if direction == 'next' else 'false')};
          const buts = Array.from(document.querySelectorAll('button, div[role="button"], svg'));
          const nav = buts.find(b => {{
            const al = (b.getAttribute && b.getAttribute('aria-label') || '').toLowerCase();
            if (want_next) return al.includes('forward') || al.includes('next') || al.includes('próximo') || al.includes('proximo') || al.includes('seguinte') || al.includes('avançar');
            return al.includes('back') || al.includes('prev') || al.includes('anterior') || al.includes('voltar');
          }});
          if (nav) {{ (nav.closest('button') || nav).click(); return true; }}
          const dpn = document.querySelector(want_next
            ? '.DayPickerNavigation_rightButton__horizontalDefault'
            : '.DayPickerNavigation_leftButton__horizontalDefault');
          if (dpn) {{ dpn.click(); return true; }}
          return false;
        }})()""")
        if not clicked:
            break
        await tab.sleep(0.25)

    picked = await _js(tab, f"""(() => {{
      const want = String({d}).padStart(1, '');
      const tds = Array.from(document.querySelectorAll('td[class*="CalendarDay"]'));
      const avail = [];
      for (const td of tds) {{
        const cls = td.className || '';
        if (/CalendarDay__outside/.test(cls)) continue;
        if (/blocked_out_of_range|blocked_calendar|__disabled/.test(cls)) continue;
        if (td.getAttribute('aria-disabled') === 'true') continue;
        const t = (td.innerText || td.textContent || '').trim();
        avail.push(t);
        if (t === want || t === String({d})) {{ td.click(); return {{ok: true, clicked: t}}; }}
      }}
      return {{ok: false, avail: avail.slice(0, 40)}};
    }})()""")
    if not (isinstance(picked, dict) and picked.get("ok")):
        avail = picked.get("avail") if isinstance(picked, dict) else []
        raise RuntimeError(f"set_date: dia {d} indisponível (dias vistos: {avail})")
    await tab.sleep(0.4)
    # fechar overlay — click neutral no body canto superior
    await _js(tab, """(() => {
      document.body.click();
      // alguns builds também respondem a ESC
      document.dispatchEvent(new KeyboardEvent('keydown', {key:'Escape', bubbles:true}));
    })()""")
    await tab.sleep(0.2)


# ---------- high-level flow ----------

async def _goto_search_page(tab) -> None:
    await tab.get(RE_URL_HORARIOS)
    await tab.sleep(2.0)
    await wait_cf(tab)
    await install_cookie_watcher(tab)
    # Aba "Nacional" (tab-1) — mesma que o ocuparlugar usa.
    for _ in range(10):
        got = await _js(tab, """(() => !!document.querySelector('#OriginStopSearchField'))()""")
        if got:
            break
        await tab.sleep(0.5)
    try:
        await click_by_id(tab, "#left-tabs-example-tab-1", timeout_s=4.0)
    except RuntimeError:
        pass  # já pode estar activo


async def _wait_for_results_or_empty(tab, timeout_s: float = 30.0) -> str:
    """Devolve 'cards' | 'empty' | 'timeout' consoante a página de resultados."""
    for _ in range(int(timeout_s * 2)):
        state = await _js(tab, """(() => {
          // Procura marcas de cards de viagem — vários selectors porque os
          // nomes jss* são hashes gerados por build, mudam entre deploys.
          const cardSel = '.MuiPaper-root.MuiCard-root, #tripInfo-addSeat-button, [class*="MuiCard"] h2';
          if (document.querySelectorAll(cardSel).length) return 'cards';
          const body = (document.body.innerText || '').toLowerCase();
          if (/não há viagens|nao ha viagens|sem viagens|não existem|nao existem|nenhuma viagem|sem resultados|não encontr|nao encontr|0 resultados|a sua pesquisa não retornou/i.test(body)) return 'empty';
          return null;
        })()""")
        if state:
            return state
        await tab.sleep(0.5)
    return "timeout"


async def _snapshot_page(tab) -> dict:
    """Snapshot curto do estado da página para debug — URL + body preview."""
    return await _js(tab, """(() => ({
      url: location.href,
      title: document.title,
      body_preview: (document.body.innerText || '').slice(0, 2500),
      has_search_bar: !!document.querySelector('#booking-search-bar-btn'),
      has_cards: document.querySelectorAll('.MuiPaper-root.MuiCard-root').length,
      origin_val: document.querySelector('#OriginStopSearchField')?.value || '',
      dest_val: document.querySelector('#DestinationStopSearchField')?.value || '',
      date_val: document.querySelector('#departureDatePicker')?.value || '',
    }))()""") or {}


async def _extract_cards_text(tab) -> list[dict]:
    """Para cada card de viagem na página de resultados, devolve
    {text, html, section} onde section é 'today' se antes do header
    'Viagens para o dia seguinte', 'next_day' depois."""
    return await _js(tab, """(() => {
      const all = Array.from(document.querySelectorAll('.MuiPaper-root.MuiCard-root'));
      // o header "Viagens para o dia seguinte" aparece como .jss492 h3 entre cards
      const nextDayHeader = document.querySelector('.jss492, [class*="nextDay"]');
      let nextDayTop = Infinity;
      if (nextDayHeader) {
        nextDayTop = nextDayHeader.getBoundingClientRect().top + window.scrollY;
      }
      return all.filter(c => c.querySelector('#tripInfo-addSeat-button') || /\\b\\d{1,2}:\\d{2}\\b/.test(c.innerText||''))
        .map(c => {
          const r = c.getBoundingClientRect();
          const yAbs = r.top + window.scrollY;
          return {
            text: (c.innerText||'').replace(/\\s+/g, ' ').trim(),
            html: c.outerHTML.slice(0, 4000),
            section: yAbs >= nextDayTop ? 'next_day' : 'today'
          };
        });
    })()""") or []


# ---------- parse ----------

_RE_HHMM = re.compile(r"\b(\d{1,2}:\d{2})\b")
_RE_DUR_DIST = re.compile(r"(\d+)h\s*(\d{1,2})?m?,?\s*(\d+)?\s*km?", re.I)
_RE_DUR = re.compile(r"(\d+)h\s*(\d{1,2})?m", re.I)
_RE_PRICE = re.compile(r"(\d+)[,.](\d{2})\s*€")
_RE_LIGACOES = re.compile(r"(\d+)\s*liga[cç][ãa]o", re.I)


def parse_card_text(text: str) -> dict | None:
    """Dá os campos lidos de um card. None se não detectar um card válido.
    Formato esperado (confirmado no HTML real passado pelo dj, 2026-10-27):
      '<preco>€ <hora_part> Covilhã <hora_cheg> Lisboa (Oriente) <lugares> direto <dur>, <km>km Itinerário Adicionar lugar'
    ou com '1 ligação' em vez de 'direto'."""
    horas = _RE_HHMM.findall(text)
    if len(horas) < 2:
        return None
    dep, arr = horas[0], horas[1]

    price = None
    pm = _RE_PRICE.search(text)
    if pm:
        price = float(f"{pm.group(1)}.{pm.group(2)}")

    direct = "direto" in text.lower() or "direct" in text.lower()
    transfers = 0
    lm = _RE_LIGACOES.search(text)
    if lm:
        transfers = int(lm.group(1))

    duration = None
    dist = None
    dm = _RE_DUR_DIST.search(text)
    if dm:
        duration = int(dm.group(1)) * 60 + int(dm.group(2) or 0)
        if dm.group(3):
            dist = int(dm.group(3))
    else:
        dm2 = _RE_DUR.search(text)
        if dm2:
            duration = int(dm2.group(1)) * 60 + int(dm2.group(2) or 0)

    return {
        "departure_time": dep,
        "arrival_time": arr,
        "duration_minutes": duration,
        "distance_km": dist,
        "price_euros": price,
        "direct": direct,
        "transfers": transfers,
    }


# ---------- state / cache ----------

@dataclass
class RunState:
    processed: dict[str, str] = field(default_factory=dict)  # key -> "ok" | "empty" | "err:<msg>"

    @staticmethod
    def key(origin: str, dest: str, date_iso: str) -> str:
        return f"{origin}|{dest}|{date_iso}"


def _load_state() -> RunState:
    if STATE_FILE.exists():
        try:
            return RunState(processed=json.loads(STATE_FILE.read_text(encoding="utf-8")))
        except json.JSONDecodeError:
            pass
    return RunState()


def _save_state(state: RunState) -> None:
    STATE_FILE.write_text(json.dumps(state.processed, ensure_ascii=False, indent=2), encoding="utf-8")


def _load_cache() -> list[dict]:
    if CACHE_FILE.exists():
        try:
            return json.loads(CACHE_FILE.read_text(encoding="utf-8"))
        except json.JSONDecodeError:
            return []
    return []


def _save_cache(rows: list[dict]) -> None:
    CACHE_FILE.write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")


# ---------- orchestrator ----------

def _load_destinations(path: Path, origin: str) -> list[str]:
    data = json.loads(path.read_text(encoding="utf-8"))
    folded = _fold(origin)
    return [s for s in data if _fold(s) != folded]


def _fold(s: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFKD", s) if not unicodedata.combining(c)).lower()


def _next_wednesday() -> str:
    today = dt.date.today()
    days = (2 - today.weekday()) % 7
    if days == 0:
        days = 7
    return (today + dt.timedelta(days=days)).isoformat()


async def _scrape_one(tab, origin: str, dest: str, date_iso: str) -> tuple[str, list[dict], str]:
    """Volta ao form, preenche, pesquisa, extrai. Devolve (status, cards_raw, data_real).
    status: 'ok' (há cartões), 'empty' (sem viagens), 'err:<msg>'.
    data_real = valor que estava no input de data quando se clicou Pesquisar
    (pode diferir de `date_iso` se set_date falhou e usámos o default do site)."""
    date_used = date_iso
    try:
        await _goto_search_page(tab)
        await pick_autocomplete(tab, "#OriginStopSearchField", origin)
        await tab.sleep(0.2)
        await pick_autocomplete(tab, "#DestinationStopSearchField", dest)
        await tab.sleep(0.2)
        try:
            await set_date(tab, date_iso)
        except RuntimeError as e:
            print(f"  [warn] set_date falhou ({e}) — continua com a data que estiver no campo", file=sys.stderr)
        date_used = await _js(tab, 'document.querySelector("input#departureDatePicker")?.value || ""') or date_iso
        await _js(tab, """(() => {
          document.activeElement && document.activeElement.blur && document.activeElement.blur();
          document.body.click();
        })()""")
        await tab.sleep(0.2)
        await click_by_id(tab, "#booking-search-bar-btn")
        # esperar navegação OU render inline
        for _ in range(30):
            url = tab.url or ""
            if "horarios-bilhetes" in url:
                break
            await tab.sleep(0.5)
        await install_cookie_watcher(tab)
        state = await _wait_for_results_or_empty(tab, timeout_s=25.0)
        if state == "empty":
            return "empty", [], date_used
        if state == "timeout":
            snap = await _snapshot_page(tab)
            (RAW_DIR / f"_timeout_{_fold(origin)}__{_fold(dest).replace(' ', '_')}.json").write_text(
                json.dumps(snap, ensure_ascii=False, indent=2), encoding="utf-8")
            return f"err:timeout_sem_cards (url={snap.get('url')} has_cards={snap.get('has_cards')})", [], date_used
        cards = await _extract_cards_text(tab)
        return "ok", cards, date_used
    except Exception as e:
        return f"err:{type(e).__name__}:{e}", [], date_used


async def _run(
    origin: str,
    date_iso: str,
    destinations: list[str],
    limit: int,
    resume: bool,
    keep_open: bool,
) -> None:
    try:
        import nodriver as uc
    except ImportError:
        print("nodriver não instalado. pip install nodriver", file=sys.stderr)
        raise SystemExit(1)
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    PROFILE.mkdir(parents=True, exist_ok=True)

    state = _load_state() if resume else RunState()
    cache_rows = _load_cache() if resume else []
    seen_keys = {(r.get("origin"), r.get("destination"), r.get("date")) for r in cache_rows}

    browser = await uc.start(
        headless=False,
        lang="pt-PT",
        user_data_dir=str(PROFILE),
        browser_args=["--window-size=1600,1000", "--lang=pt-PT"],
    )
    try:
        tab = browser.main_tab
        total = min(len(destinations), limit) if limit > 0 else len(destinations)
        n_ok = n_empty = n_err = 0
        processed_now = 0
        for i, dest in enumerate(destinations[:total]):
            key = RunState.key(origin, dest, date_iso)
            if resume and key in state.processed:
                print(f"[{i+1}/{total}] skip (resume) {dest}", flush=True)
                continue
            print(f"\n[{i+1}/{total}] {origin} -> {dest} @ {date_iso}", flush=True)
            status, cards, date_used = await _scrape_one(tab, origin, dest, date_iso)
            # dump raw sempre (para debug / reparser offline)
            raw_name = f"{_fold(origin)}__{_fold(dest).replace(' ', '_').replace('/', '-')}__{date_iso}.json"
            (RAW_DIR / raw_name).write_text(
                json.dumps({"origin": origin, "destination": dest, "date": date_iso,
                            "date_used": date_used, "status": status, "cards": cards},
                           ensure_ascii=False, indent=2),
                encoding="utf-8",
            )
            if status == "ok":
                for c in cards:
                    if c.get("section") == "next_day":
                        continue
                    parsed = parse_card_text(c.get("text", ""))
                    if not parsed:
                        continue
                    key_row = (origin, dest, date_iso)
                    if key_row in seen_keys and (parsed["departure_time"] in {r["departure_time"] for r in cache_rows if r["origin"] == origin and r["destination"] == dest and r["date"] == date_iso}):
                        continue
                    row = asdict(ScrapedDeparture(
                        operator="Rede Expressos",
                        origin=origin,
                        destination=dest,
                        date=date_iso,
                        departure_time=parsed["departure_time"],
                        arrival_time=parsed["arrival_time"],
                        duration_minutes=parsed["duration_minutes"],
                        distance_km=parsed["distance_km"],
                        price_euros=parsed["price_euros"],
                        direct=parsed["direct"],
                        transfers=parsed["transfers"],
                    ))
                    cache_rows.append(row)
                n_ok += 1
                print(f"  +{len(cards)} cards", flush=True)
            elif status == "empty":
                n_empty += 1
                print("  (sem viagens)", flush=True)
            else:
                n_err += 1
                print(f"  ERR: {status}", file=sys.stderr, flush=True)
            state.processed[key] = status
            processed_now += 1
            # guardar após CADA par — não perder progresso
            _save_cache(cache_rows)
            _save_state(state)
        print(
            f"\n[done] ok={n_ok} empty={n_empty} err={n_err} total_novos_processados={processed_now} "
            f"total_rows_cache={len(cache_rows)} em {CACHE_FILE}"
        )
    finally:
        if keep_open:
            print("[keep-open] Browser aberto. Ctrl+C para fechar.", flush=True)
            try:
                while True:
                    await asyncio.sleep(5)
            except (KeyboardInterrupt, asyncio.CancelledError):
                pass
        try:
            browser.stop()
        except Exception:
            pass


# ---------- CLI ----------

def parse_args() -> argparse.Namespace:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--origin", required=True)
    ap.add_argument("--date", default=_next_wednesday(),
                    help="YYYY-MM-DD (default: próxima quarta)")
    ap.add_argument("--destinations-from", default=str(DEFAULT_STOPS_FILE),
                    help=f"ficheiro JSON com lista de destinos (default: {DEFAULT_STOPS_FILE})")
    ap.add_argument("--limit", type=int, default=0,
                    help="processa só os primeiros N destinos (0=todos)")
    ap.add_argument("--resume", action="store_true",
                    help="salta pares já processados (de runs anteriores)")
    ap.add_argument("--keep-open", action="store_true")
    ap.add_argument("--only", help="testa só este destino (ex: 'Lisboa (Oriente)')")
    return ap.parse_args()


def _assert_selftest() -> None:
    """Smoke test parse — não precisa de browser. Formatos dos HTMLs reais
    passados pelo dj em 2026-10-27."""
    text = ("6,95€ 02:20 Covilhã 05:35 Lisboa (Oriente) 1 Lugar a 6,95€ "
            "direto 03h 15m, 274km Itinerário Adicionar lugar")
    r = parse_card_text(text)
    assert r == {"departure_time": "02:20", "arrival_time": "05:35",
                 "duration_minutes": 195, "distance_km": 274,
                 "price_euros": 6.95, "direct": True, "transfers": 0}, r
    text2 = ("15,80€ 11:30 Covilhã 17:25 Lisboa (Oriente) "
             "1 ligação 05h 55m, 415km Itinerário Adicionar lugar")
    r2 = parse_card_text(text2)
    assert r2["departure_time"] == "11:30" and r2["arrival_time"] == "17:25", r2
    assert r2["duration_minutes"] == 355 and r2["distance_km"] == 415, r2
    assert r2["direct"] is False and r2["transfers"] == 1, r2
    text3 = ("12,45€ 16:35 Covilhã 19:50 Lisboa (Oriente) 2 Lugares a 12,45€ "
             "direto 03h 15m, 281km Itinerário Adicionar lugar")
    r3 = parse_card_text(text3)
    assert r3["price_euros"] == 12.45, r3
    # texto sem hora não deve devolver cartão
    assert parse_card_text("Viagens para o dia seguinte") is None
    # texto curto só com 1 hora não é cartão
    assert parse_card_text("algo às 08:30") is None


if __name__ == "__main__":
    _assert_selftest()
    args = parse_args()
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", args.date):
        print(f"data inválida: {args.date}", file=sys.stderr)
        raise SystemExit(1)
    dests_path = Path(args.destinations_from)
    if not dests_path.exists():
        print(f"ficheiro de destinos não encontrado: {dests_path}", file=sys.stderr)
        raise SystemExit(1)
    destinations = _load_destinations(dests_path, args.origin)
    if args.only:
        destinations = [args.only]
    print(f"[cfg] origin={args.origin} date={args.date} destinos={len(destinations)} limit={args.limit or 'all'} resume={args.resume}")
    asyncio.run(_run(args.origin, args.date, destinations, args.limit, args.resume, args.keep_open))
