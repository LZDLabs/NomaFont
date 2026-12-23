-- Pedidos de APK. Só a função "oficina" acessa: RLS ligado e nenhuma permissão pública.
create table public.oficina_pedidos (
  id uuid primary key default gen_random_uuid(),
  segredo uuid not null default gen_random_uuid(),
  criado timestamptz not null default now(),
  mudado timestamptz not null default now(),
  pedido text not null check (length(pedido) between 3 and 4000),
  anterior uuid references public.oficina_pedidos (id) on delete set null,
  estado text not null default 'na_fila' check (estado in ('na_fila', 'fazendo', 'pronto', 'falhou')),
  passos text[] not null default '{}',
  nome text,
  pacote text,
  erro text
);
alter table public.oficina_pedidos enable row level security;
revoke all on public.oficina_pedidos from anon, authenticated;
create index oficina_pedidos_fila on public.oficina_pedidos (criado) where estado = 'na_fila';
create index oficina_pedidos_anterior on public.oficina_pedidos (anterior);

-- Entrega o pedido mais antigo a uma máquina só. Pedido parado há 60 minutos volta para a fila.
create function public.oficina_pegar() returns setof public.oficina_pedidos
language sql security invoker set search_path = '' as $$
  update public.oficina_pedidos set estado = 'fazendo', mudado = now(), passos = '{}'
  where id = (
    select id from public.oficina_pedidos
    where estado = 'na_fila' or (estado = 'fazendo' and mudado < now() - interval '60 minutes')
    order by criado limit 1 for update skip locked
  ) returning *;
$$;
create function public.oficina_passo(quem uuid, texto text) returns void
language sql security invoker set search_path = '' as $$
  update public.oficina_pedidos set passos = (passos || left(texto, 200))[greatest(1, cardinality(passos) - 58):], mudado = now() where id = quem;
$$;
revoke execute on function public.oficina_pegar(), public.oficina_passo(uuid, text) from public, anon, authenticated;
grant execute on function public.oficina_pegar(), public.oficina_passo(uuid, text) to service_role;
grant all on public.oficina_pedidos to service_role;

insert into storage.buckets (id, name, public, file_size_limit) values ('oficina', 'oficina', false, 50000000);
