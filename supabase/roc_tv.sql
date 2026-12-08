-- Roc IPTV: devices (7-day trial, activation by the owner) and the playlists people add from their phone.
-- Run once in Supabase → SQL Editor. Safe to run again.

create table if not exists public.roc_devices (
  mac          text primary key,
  device_key   text not null,
  first_seen   timestamptz not null default now(),
  last_seen    timestamptz not null default now(),
  trial_days   int not null default 7,
  paid_until   timestamptz,
  blocked      boolean not null default false,
  note         text not null default '',
  app_version  text not null default ''
);

create table if not exists public.roc_playlists (
  id          bigint generated always as identity primary key,
  mac         text not null references public.roc_devices(mac) on delete cascade,
  name        text not null default '',
  kind        text not null check (kind in ('XTREAM','M3U','MAC')),
  url         text not null,
  username    text not null default '',
  password    text not null default '',
  portal_mac  text not null default '',
  created_at  timestamptz not null default now()
);
create index if not exists roc_playlists_mac on public.roc_playlists(mac);

-- who may open the owner panel (add yourself with the line at the end of this file)
create table if not exists public.roc_admins (user_id uuid primary key references auth.users(id) on delete cascade);

alter table public.roc_devices   enable row level security;
alter table public.roc_playlists enable row level security;
alter table public.roc_admins    enable row level security;

create or replace function public.roc_is_admin() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.roc_admins where user_id = auth.uid());
$$;

-- only the owner reads / changes the tables directly; the TV and the phone page go through the functions below
drop policy if exists roc_devices_admin on public.roc_devices;
create policy roc_devices_admin on public.roc_devices for all using (public.roc_is_admin()) with check (public.roc_is_admin());
drop policy if exists roc_playlists_admin on public.roc_playlists;
create policy roc_playlists_admin on public.roc_playlists for all using (public.roc_is_admin()) with check (public.roc_is_admin());
drop policy if exists roc_admins_self on public.roc_admins;
create policy roc_admins_self on public.roc_admins for select using (user_id = auth.uid());

-- status of one device: {ok, trial, until, days_left, blocked}
create or replace function public.roc_status(d public.roc_devices) returns jsonb
language sql stable as $$
  select jsonb_build_object(
    'ok',        not d.blocked and greatest(coalesce(d.paid_until, 'epoch'), d.first_seen + make_interval(days => d.trial_days)) > now(),
    'trial',     coalesce(d.paid_until, 'epoch') <= now(),
    'until',     greatest(coalesce(d.paid_until, 'epoch'), d.first_seen + make_interval(days => d.trial_days)),
    'days_left', greatest(0, ceil(extract(epoch from (greatest(coalesce(d.paid_until, 'epoch'), d.first_seen + make_interval(days => d.trial_days)) - now())) / 86400)::int),
    'blocked',   d.blocked
  );
$$;

-- called by the TV at start: registers the device the first time (trial starts), returns its status
create or replace function public.roc_check(p_mac text, p_key text, p_version text default '') returns jsonb
language plpgsql security definer set search_path = public as $$
declare d public.roc_devices;
begin
  if p_mac is null or length(p_mac) < 11 or p_key is null or length(p_key) < 16 then raise exception 'bad device'; end if;
  select * into d from public.roc_devices where mac = upper(p_mac);
  if not found then
    insert into public.roc_devices(mac, device_key, app_version) values (upper(p_mac), p_key, coalesce(p_version, '')) returning * into d;
  elsif d.device_key <> p_key then
    raise exception 'wrong key';
  else
    update public.roc_devices set last_seen = now(), app_version = coalesce(p_version, '') where mac = d.mac returning * into d;
  end if;
  return public.roc_status(d);
end $$;

-- the playlists of one device (TV and phone page)
create or replace function public.roc_get_playlists(p_mac text, p_key text) returns setof public.roc_playlists
language sql stable security definer set search_path = public as $$
  select p.* from public.roc_playlists p join public.roc_devices d on d.mac = p.mac
  where d.mac = upper(p_mac) and d.device_key = p_key order by p.created_at;
$$;

-- phone page: status of the device
create or replace function public.roc_device(p_mac text, p_key text) returns jsonb
language sql stable security definer set search_path = public as $$
  select public.roc_status(d) || jsonb_build_object('mac', d.mac) from public.roc_devices d where d.mac = upper(p_mac) and d.device_key = p_key;
$$;

create or replace function public.roc_add_playlist(p_mac text, p_key text, p_name text, p_kind text, p_url text,
  p_user text default '', p_pass text default '', p_portal_mac text default '') returns bigint
language plpgsql security definer set search_path = public as $$
declare new_id bigint;
begin
  if not exists (select 1 from public.roc_devices where mac = upper(p_mac) and device_key = p_key) then raise exception 'wrong device'; end if;
  if (select count(*) from public.roc_playlists where mac = upper(p_mac)) >= 20 then raise exception 'too many'; end if;
  insert into public.roc_playlists(mac, name, kind, url, username, password, portal_mac)
  values (upper(p_mac), left(coalesce(p_name, ''), 60), p_kind, left(p_url, 500), left(coalesce(p_user, ''), 120), left(coalesce(p_pass, ''), 120), upper(left(coalesce(p_portal_mac, ''), 17)))
  returning id into new_id;
  return new_id;
end $$;

create or replace function public.roc_delete_playlist(p_mac text, p_key text, p_id bigint) returns void
language sql security definer set search_path = public as $$
  delete from public.roc_playlists p using public.roc_devices d
  where p.id = p_id and p.mac = d.mac and d.mac = upper(p_mac) and d.device_key = p_key;
$$;

revoke all on function public.roc_check(text, text, text), public.roc_get_playlists(text, text), public.roc_device(text, text),
  public.roc_add_playlist(text, text, text, text, text, text, text, text), public.roc_delete_playlist(text, text, bigint) from public;
grant execute on function public.roc_check(text, text, text), public.roc_get_playlists(text, text), public.roc_device(text, text),
  public.roc_add_playlist(text, text, text, text, text, text, text, text), public.roc_delete_playlist(text, text, bigint) to anon, authenticated;

-- OWNER: after you create your account on the panel page (Owner → Sign up), make yourself the owner:
-- insert into public.roc_admins(user_id) select id from auth.users where email = 'YOUR_EMAIL_HERE' on conflict do nothing;
