"""Download e leitura de feeds GTFS (formato standard de horários de transporte
público). Fontes em Portugal: dados.gov.pt e MobilityDatabase.org.

Um feed GTFS é um .zip com ficheiros CSV: stops.txt, routes.txt, trips.txt,
stop_times.txt, calendar.txt, etc. Para o MVP só precisamos de um subconjunto.
"""

from pathlib import Path
import zipfile

import pandas as pd

GTFS_DIR = Path(__file__).parent.parent / "data" / "gtfs"

REQUIRED_FILES = ["stops.txt", "routes.txt", "trips.txt", "stop_times.txt"]


def download_gtfs_feed(url: str, operator_name: str) -> Path:
    """Descarrega um feed GTFS (.zip) de um operador para data/gtfs/<operator_name>.zip.

    TODO(Zé): implementar o download real (requests.get + guardar em disco).
    Feeds a considerar: Carris, Metro de Lisboa (dados.gov.pt ou MobilityDatabase.org).
    """
    raise NotImplementedError("download_gtfs_feed ainda não está implementado")


def load_gtfs_feed(zip_path: Path) -> dict[str, pd.DataFrame]:
    """Lê um .zip GTFS e devolve um dict {nome_do_ficheiro: DataFrame}."""
    tables: dict[str, pd.DataFrame] = {}
    with zipfile.ZipFile(zip_path) as archive:
        for filename in REQUIRED_FILES:
            if filename in archive.namelist():
                with archive.open(filename) as f:
                    tables[filename.replace(".txt", "")] = pd.read_csv(f)
    return tables


def import_to_database(tables: dict[str, pd.DataFrame]) -> None:
    """Grava as tabelas GTFS na base de dados definida pelo Diogo (paragens, linhas, horários).

    TODO(Zé + Diogo): decidir o schema (PostgreSQL/PostGIS) e implementar a escrita.
    """
    raise NotImplementedError("import_to_database ainda não está implementado")


if __name__ == "__main__":
    GTFS_DIR.mkdir(parents=True, exist_ok=True)
    print(f"Pasta de feeds GTFS: {GTFS_DIR}")
    print("Coloca aqui os .zip descarregados de dados.gov.pt ou MobilityDatabase.org")
