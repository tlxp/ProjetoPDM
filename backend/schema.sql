-- Correr uma vez no Supabase: SQL Editor -> New query -> colar -> Run.
create table locais (nome text primary key, lat double precision not null, lng double precision not null, cidade boolean not null);
create table rotas (
  id bigint generated always as identity primary key,
  origem text not null references locais(nome),
  destino text not null references locais(nome),
  dia text not null default 'seg-qui',  -- tipo de dia: seg-qui | sex | sab | dom
  partida text not null,       -- slot "HH:MM" para que foi calculada
  preco numeric not null,
  duracao integer not null,    -- minutos
  chegada text not null,
  transbordos integer not null,
  opcao jsonb not null         -- RouteOption completa (troços e caminhos)
);
create index rotas_par on rotas (origem, destino, dia);
-- Sem policies: só o backend (secret key) lê e escreve; a publishable key não vê nada.
alter table locais enable row level security;
alter table rotas enable row level security;

-- Migração para uma BD criada antes de existir a coluna `dia` (inofensiva se já existir). Correr a partir daqui.
alter table rotas add column if not exists dia text not null default 'seg-qui';
drop index if exists rotas_par;
create index rotas_par on rotas (origem, destino, dia);

-- Função chamada diretamente pela app (POST {SUPABASE_URL}/rest/v1/rpc/rotas, com a publishable key).
-- security definer: lê as tabelas (com RLS) em nome do dono; a app só vê o resultado. Substitui o POST /rotas do backend.
-- Mesmo contrato: {origin, destination, departureTime, sortBy} -> {options: [...]}.
-- Cada ponto liga-se ao local do catálogo mais próximo (até 15 km). Se a origem for uma cidade ("Lisboa · Oriente"),
-- juntam-se as rotas de todos os locais dessa cidade (Santa Apolónia e Oriente), porque a Rede Expressos sai de
-- paragens diferentes das da CP e o motor só anda 1200 m a pé até uma paragem.
-- O tipo de dia (seg-qui, sex, sab, dom) vem da data do pedido (hoje, ou a de "YYYY-MM-DDTHH:MM").
-- shortcut: horas fixas de 2 em 2 h (a hora pedida usa o grupo anterior e o seguinte); feriados usam o tipo do dia da semana; só há rotas cidade -> Covilhã e Covilhã -> Covilhã, em horas fixas; recarregar com export_db.py.
create or replace function rotas(origin jsonb, destination jsonb, "departureTime" text default 'now', "sortBy" text default 'DURATION')
returns jsonb language plpgsql security definer set search_path = public stable as $$
declare o text; d text; t text; os text[]; dt date; tipo_dia text; s0 text; s1 text;
begin
  dt := case when "departureTime" like '____-__-__T%' then left("departureTime", 10)::date else (now() at time zone 'Europe/Lisbon')::date end;
  tipo_dia := case extract(isodow from dt)::int when 5 then 'sex' when 6 then 'sab' when 7 then 'dom' else 'seg-qui' end;
  t := case when "departureTime" is null or "departureTime" = 'now'
            then to_char(now() at time zone 'Europe/Lisbon', 'HH24:MI') else right("departureTime", 5) end;
  select nome into o from (select nome, sqrt(power((lat - (origin->>'lat')::float) * 111320, 2)
         + power((lng - (origin->>'lng')::float) * 111320 * cos(radians(lat)), 2)) as m from locais) x
    where m <= 15000 order by m limit 1;
  select nome into d from (select nome, sqrt(power((lat - (destination->>'lat')::float) * 111320, 2)
         + power((lng - (destination->>'lng')::float) * 111320 * cos(radians(lat)), 2)) as m from locais) x
    where m <= 15000 order by m limit 1;
  select case when cidade then array(select nome from locais where split_part(nome, ' · ', 1) = split_part(o, ' · ', 1))
              else array[o] end into os from locais where nome = o;
  -- As rotas foram calculadas a horas fixas (06:00, 08:00...). Para uma hora pedida usam-se o grupo anterior e o seguinte
  -- (ex: 11:00 -> 10:00 e 12:00) e ficam só as opções cujo 1.º veículo sai >= à hora pedida, sem repetidas.
  select coalesce(max(partida) filter (where partida <= t), min(partida)) into s0 from rotas where destino = d and dia = tipo_dia;
  select coalesce(min(partida) filter (where partida > t), s0) into s1 from rotas where destino = d and dia = tipo_dia;
  return jsonb_build_object('options', coalesce((
    -- id único: o motor numera as opções por pesquisa (opt-1, opt-2...) e agora há várias origens
    select jsonb_agg(jsonb_set(r.opcao, '{id}', to_jsonb(r.origem || '|' || r.dia || '|' || r.partida || '|' || (r.opcao->>'id')))
           order by (case when "sortBy" = 'PRICE' then r.preco end), (case when "sortBy" = 'ARRIVAL' then r.chegada end), r.duracao, r.preco)
    from (
      -- dep = saída do 1.º veículo (a 1.ª saída é o troço a pé até à paragem, que pode ser 1 min antes)
      select distinct on (y.origem, y.dep, y.chegada, y.preco) y.*
      from (
        select x.*, coalesce(jsonb_path_query_first(x.opcao, '$.legs[*] ? (@.mode != "WALK").departureTime') #>> '{}',
                             x.opcao->'legs'->0->>'departureTime') as dep
        from rotas x
        where x.destino = d and x.dia = tipo_dia and x.origem = any(os) and x.partida between s0 and s1
      ) y
      where y.dep >= t
      order by y.origem, y.dep, y.chegada, y.preco, y.partida
    ) r), '[]'::jsonb));
end $$;
grant execute on function rotas(jsonb, jsonb, text, text) to anon, authenticated;
