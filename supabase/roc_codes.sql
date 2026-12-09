-- Roc IPTV: activation codes. Run once in Supabase → SQL Editor (after roc_tv.sql). Safe to run again.

create table if not exists public.roc_codes (
  code        text primary key,
  days        int not null check (days > 0),
  note        text not null default '',
  created_at  timestamptz not null default now(),
  used_by     text references public.roc_devices(mac) on delete set null,
  used_at     timestamptz
);
alter table public.roc_codes enable row level security;
drop policy if exists roc_codes_admin on public.roc_codes;
create policy roc_codes_admin on public.roc_codes for all using (public.roc_is_admin()) with check (public.roc_is_admin());

-- the TV sends a code: if it exists and was never used, the TV is activated for its days (36500 days = for life)
create or replace function public.roc_redeem(p_mac text, p_key text, p_code text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare d public.roc_devices; c public.roc_codes;
begin
  select * into d from public.roc_devices where mac = upper(p_mac) and device_key = p_key;
  if not found then raise exception 'wrong device'; end if;
  select * into c from public.roc_codes where code = upper(regexp_replace(coalesce(p_code, ''), '\s', '', 'g')) for update;
  if not found then raise exception 'code not found'; end if;
  if c.used_by is not null then raise exception 'code already used'; end if;
  update public.roc_devices set blocked = false,
    paid_until = case when c.days >= 36500 then timestamptz '2099-12-31'
                      else greatest(coalesce(paid_until, now()), now()) + make_interval(days => c.days) end
  where mac = d.mac returning * into d;
  update public.roc_codes set used_by = d.mac, used_at = now() where code = c.code;
  return public.roc_status(d);
end $$;

revoke all on function public.roc_redeem(text, text, text) from public;
grant execute on function public.roc_redeem(text, text, text) to anon, authenticated;
