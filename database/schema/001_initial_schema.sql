-- =========================================================
-- Projeto Covilha Desloca
-- Estrutura inicial da base de dados PostgreSQL (Neon)
-- =========================================================

-- 1. OPERADORES

CREATE TABLE IF NOT EXISTS operators (
    id SERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL
);

-- 2. PARAGENS

CREATE TABLE IF NOT EXISTS stops (
    id SERIAL PRIMARY KEY,
    source VARCHAR(50) NOT NULL,
    source_stop_id VARCHAR(150) NOT NULL,
    operator_id INTEGER REFERENCES operators(id),
    name VARCHAR(200) NOT NULL,
    short_name VARCHAR(100),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,

    UNIQUE (source, source_stop_id),

    CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
);

-- 3. LINHAS

CREATE TABLE IF NOT EXISTS routes (
    id SERIAL PRIMARY KEY,
    source VARCHAR(50) NOT NULL,
    source_route_id VARCHAR(150) NOT NULL,
    operator_id INTEGER REFERENCES operators(id),
    name VARCHAR(200) NOT NULL,
    short_name VARCHAR(100),
    color VARCHAR(30),
    is_active BOOLEAN DEFAULT TRUE,
    shape_encoded TEXT,

    UNIQUE (source, source_route_id)
);

-- 4. SEQUENCIA DE PARAGENS DAS LINHAS

CREATE TABLE IF NOT EXISTS route_stops (
    route_id INTEGER NOT NULL REFERENCES routes(id) ON DELETE CASCADE,
    stop_id INTEGER NOT NULL REFERENCES stops(id),
    stop_sequence INTEGER NOT NULL,

    PRIMARY KEY (route_id, stop_sequence),
    CHECK (stop_sequence >= 0)
);

-- 5. CALENDARIOS DOS SERVICOS

CREATE TABLE IF NOT EXISTS services (
    id SERIAL PRIMARY KEY,
    source VARCHAR(50) NOT NULL,
    source_service_id VARCHAR(150) NOT NULL,
    monday BOOLEAN DEFAULT FALSE,
    tuesday BOOLEAN DEFAULT FALSE,
    wednesday BOOLEAN DEFAULT FALSE,
    thursday BOOLEAN DEFAULT FALSE,
    friday BOOLEAN DEFAULT FALSE,
    saturday BOOLEAN DEFAULT FALSE,
    sunday BOOLEAN DEFAULT FALSE,
    start_date DATE,
    end_date DATE,

    UNIQUE (source, source_service_id),

    CHECK (start_date IS NULL OR end_date IS NULL OR start_date <= end_date)
);

-- 6. EXCECOES AOS CALENDARIOS

CREATE TABLE IF NOT EXISTS service_exceptions (
    service_id INTEGER NOT NULL REFERENCES services(id) ON DELETE CASCADE,
    exception_date DATE NOT NULL,
    exception_type SMALLINT NOT NULL,

    PRIMARY KEY (service_id, exception_date),
    CHECK (exception_type IN (1, 2))
);

-- 7. VIAGENS

CREATE TABLE IF NOT EXISTS trips (
    id SERIAL PRIMARY KEY,
    source VARCHAR(50) NOT NULL,
    source_trip_id VARCHAR(200) NOT NULL,
    route_id INTEGER NOT NULL REFERENCES routes(id),
    service_id INTEGER NOT NULL REFERENCES services(id),
    headsign VARCHAR(200),

    UNIQUE (source, source_trip_id)
);

-- 8. HORAS DE PASSAGEM DAS VIAGENS

CREATE TABLE IF NOT EXISTS stop_times (
    trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    stop_id INTEGER NOT NULL REFERENCES stops(id),
    stop_sequence INTEGER NOT NULL,
    arrival_minutes INTEGER,
    departure_minutes INTEGER,

    PRIMARY KEY (trip_id, stop_sequence),

    CHECK (stop_sequence >= 0),
    CHECK (arrival_minutes IS NULL OR arrival_minutes >= 0),
    CHECK (departure_minutes IS NULL OR departure_minutes >= 0)
);

-- 9. HORARIOS ORIGINAIS DA COVILHA MOBILIDADE

CREATE TABLE IF NOT EXISTS urban_schedules (
    id SERIAL PRIMARY KEY,
    route_id INTEGER NOT NULL REFERENCES routes(id),
    source_schedule_id VARCHAR(150),
    direction VARCHAR(150),
    source_type VARCHAR(30),
    document_name VARCHAR(255),
    source_url TEXT,
    imported_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (source_schedule_id, route_id),
    CHECK (source_type IS NULL OR source_type IN ('texto', 'ocr'))
);

-- 10. COLUNAS DOS HORARIOS (TIPOS DE DIA / VIAGENS)

CREATE TABLE IF NOT EXISTS urban_schedule_columns (
    id SERIAL PRIMARY KEY,
    schedule_id INTEGER NOT NULL
        REFERENCES urban_schedules(id) ON DELETE CASCADE,
    column_index INTEGER NOT NULL,
    day_type_header VARCHAR(150) NOT NULL,

    UNIQUE (schedule_id, column_index),
    CHECK (column_index >= 0)
);

-- 11. PARAGENS DOS HORARIOS URBANOS
-- Cada ocorrencia e guardada separadamente, mesmo que o nome se repita.

CREATE TABLE IF NOT EXISTS urban_schedule_stops (
    id SERIAL PRIMARY KEY,
    schedule_id INTEGER NOT NULL
        REFERENCES urban_schedules(id) ON DELETE CASCADE,
    stop_sequence INTEGER NOT NULL,
    stop_name VARCHAR(200) NOT NULL,

    UNIQUE (schedule_id, stop_sequence),
    CHECK (stop_sequence >= 0)
);

-- 12. HORAS ORIGINAIS EXTRAIDAS DOS PDFS

CREATE TABLE IF NOT EXISTS urban_schedule_times (
    schedule_stop_id INTEGER NOT NULL
        REFERENCES urban_schedule_stops(id) ON DELETE CASCADE,
    schedule_column_id INTEGER NOT NULL
        REFERENCES urban_schedule_columns(id) ON DELETE CASCADE,
    time_minutes INTEGER,

    PRIMARY KEY (schedule_stop_id, schedule_column_id),
    CHECK (time_minutes IS NULL OR time_minutes >= 0)
);

-- 13. TARIFARIOS CP

CREATE TABLE IF NOT EXISTS fares (
    id SERIAL PRIMARY KEY,
    service_type VARCHAR(30) NOT NULL,
    origin_name VARCHAR(200) NOT NULL,
    destination_name VARCHAR(200) NOT NULL,
    price NUMERIC(8, 2) NOT NULL,
    valid_from DATE,
    source VARCHAR(100),

    CHECK (price >= 0),
    UNIQUE (service_type, origin_name, destination_name, valid_from)
);

-- 14. REGISTO DAS IMPORTACOES

CREATE TABLE IF NOT EXISTS data_imports (
    id SERIAL PRIMARY KEY,
    source VARCHAR(100) NOT NULL,
    imported_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(30) NOT NULL,
    records_imported INTEGER DEFAULT 0,
    source_version VARCHAR(150),
    details TEXT,

    CHECK (records_imported >= 0)
);

-- =========================================================
-- INDICES PARA ACELERAR AS CONSULTAS
-- =========================================================

CREATE INDEX IF NOT EXISTS idx_stops_operator
    ON stops(operator_id);

CREATE INDEX IF NOT EXISTS idx_routes_operator
    ON routes(operator_id);

CREATE INDEX IF NOT EXISTS idx_route_stops_stop
    ON route_stops(stop_id);

CREATE INDEX IF NOT EXISTS idx_trips_route
    ON trips(route_id);

CREATE INDEX IF NOT EXISTS idx_trips_service
    ON trips(service_id);

CREATE INDEX IF NOT EXISTS idx_stop_times_stop
    ON stop_times(stop_id);

CREATE INDEX IF NOT EXISTS idx_urban_schedules_route
    ON urban_schedules(route_id);

CREATE INDEX IF NOT EXISTS idx_fares_stations
    ON fares(origin_name, destination_name);

CREATE INDEX IF NOT EXISTS idx_data_imports_source
    ON data_imports(source, imported_at DESC);


-- 15. PARTIDAS INTERURBANAS (REDE EXPRESSOS / FLIXBUS)

CREATE TABLE IF NOT EXISTS intercity_departures (
    id SERIAL PRIMARY KEY,
    source_departure_id VARCHAR(200) NOT NULL UNIQUE,
    operator_id INTEGER NOT NULL REFERENCES operators(id),
    origin_stop_id INTEGER NOT NULL REFERENCES stops(id),
    destination_stop_id INTEGER NOT NULL REFERENCES stops(id),
    departure_minutes INTEGER,
    duration_minutes INTEGER NOT NULL,
    price_euros NUMERIC(8, 2),
    approximate BOOLEAN NOT NULL DEFAULT FALSE,
    note TEXT,

    CHECK (departure_minutes IS NULL OR departure_minutes >= 0),
    CHECK (duration_minutes > 0),
    CHECK (price_euros IS NULL OR price_euros >= 0),
    CHECK (origin_stop_id <> destination_stop_id)
);

CREATE INDEX IF NOT EXISTS idx_intercity_departures_stops
    ON intercity_departures(origin_stop_id, destination_stop_id);

CREATE INDEX IF NOT EXISTS idx_intercity_departures_operator
    ON intercity_departures(operator_id);
