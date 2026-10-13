"""Download e leitura de feeds GTFS (formato standard de horários de transporte
público). Fontes em Portugal: dados.gov.pt e MobilityDatabase.org.

Um feed GTFS é um .zip com ficheiros CSV: stops.txt, routes.txt, trips.txt,
stop_times.txt, calendar.txt, etc. Para o MVP só precisamos de um subconjunto.
"""

from pathlib import Path
import zipfile

import pandas as pd
import requests

GTFS_DIR = Path(__file__).parent.parent / "data" / "gtfs"

REQUIRED_FILES = ["stops.txt", "routes.txt", "trips.txt", "stop_times.txt"]

REQUEST_TIMEOUT = 60
HEADERS = {"User-Agent": "Mozilla/5.0 (compatible; ProjetoPDM-data-engine/0.1)"}


def download_gtfs_feed(url: str, operator_name: str) -> Path:
    """Descarrega um feed GTFS (.zip) de um operador para data/gtfs/<operator_name>.zip.

    Feeds confirmados para a região da Covilhã:
    - CP (Comboios de Portugal, inclui Linha da Beira Baixa): https://publico.cp.pt/gtfs/gtfs.zip
      (feed oficial, atualizado diariamente — ver src/sources/cp_gtfs.py)
    """
    destination_dir = GTFS_DIR / operator_name
    destination_dir.mkdir(parents=True, exist_ok=True)
    destination = destination_dir / f"{operator_name}.zip"

    response = requests.get(url, headers=HEADERS, timeout=REQUEST_TIMEOUT)
    response.raise_for_status()
    destination.write_bytes(response.content)
    return destination


def load_gtfs_feed(zip_path: Path) -> dict[str, pd.DataFrame]:
    """Lê um .zip GTFS e devolve um dict {nome_do_ficheiro: DataFrame}."""
    tables: dict[str, pd.DataFrame] = {}
    with zipfile.ZipFile(zip_path) as archive:
        for filename in REQUIRED_FILES:
            if filename in archive.namelist():
                with archive.open(filename) as f:
                    tables[filename.replace(".txt", "")] = pd.read_csv(f)
    return tables


DEFAULT_DB_PATH = GTFS_DIR.parent / "transport.db"


def import_to_database(tables: dict[str, pd.DataFrame], db_path: Path = DEFAULT_DB_PATH) -> Path:
    """Grava as tabelas GTFS (paragens, linhas, viagens, horários) numa base
    SQLite — uma tabela por ficheiro GTFS, com as mesmas colunas.

    SQLite é o ponto de partida (sem servidor, vem com o Python). Quando o
    Diogo fechar o schema PostgreSQL/PostGIS, basta trocar o destino de
    `to_sql` por um engine SQLAlchemy — os DataFrames já têm as colunas GTFS.
    """
    import sqlite3

    db_path.parent.mkdir(parents=True, exist_ok=True)
    with sqlite3.connect(db_path) as connection:
        for name, frame in tables.items():
            frame.to_sql(name, connection, if_exists="replace", index=False)
    return db_path


if __name__ == "__main__":
    GTFS_DIR.mkdir(parents=True, exist_ok=True)
    print(f"Pasta de feeds GTFS: {GTFS_DIR}")
    print("Coloca aqui os .zip descarregados de dados.gov.pt ou MobilityDatabase.org")
