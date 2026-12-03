-- Owners claim their place ("I run this place"); once an admin approves, they edit it directly.
-- Owners may change practical details only: never kashrus (hechsher, meat/dairy, tags), address, map position,
-- status, source or photos. Every owner change is logged so an admin can see and undo it.

-- 1. Claims
create table if not exists public.place_claims (
  id uuid primary key default gen_random_uuid(),
  place_id uuid not null references public.places(id) on delete cascade,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  role text not null check (role in ('owner', 'manager', 'gabbai', 'rabbi', 'staff', 'other')),
  contact_name text check (length(contact_name) <= 120),
  phone text not null check (length(trim(phone)) between 5 and 40),
  email text check (length(email) <= 200),
  note text check (length(note) <= 1000),
  status text not null default 'pending' check (status in ('pending', 'approved', 'rejected', 'revoked')),
  created_at timestamptz not null default now(),
  reviewed_at timestamptz,
  reviewed_by uuid references auth.users(id) on delete set null,
  unique (place_id, user_id)
);
create index if not exists place_claims_status on public.place_claims (status, created_at);
alter table public.place_claims enable row level security;

drop policy if exists "Users claim approved places" on public.place_claims;
create policy "Users claim approved places" on public.place_claims for insert with check (
  auth.uid() = user_id and status = 'pending' and reviewed_at is null and reviewed_by is null
  and exists (select 1 from public.places p where p.id = place_id and p.status = 'approved'));
drop policy if exists "Users see own claims" on public.place_claims;
create policy "Users see own claims" on public.place_claims for select using (auth.uid() = user_id or public.is_admin());
drop policy if exists "Admins manage claims" on public.place_claims;
create policy "Admins manage claims" on public.place_claims for all using (public.is_admin()) with check (public.is_admin());
grant select, insert on public.place_claims to authenticated;

-- 2. Is the current user an approved owner/manager of this place?
create or replace function public.is_place_manager(p_place uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from place_claims c
                 where c.place_id = p_place and c.user_id = auth.uid() and c.status = 'approved')
$$;
grant execute on function public.is_place_manager(uuid) to authenticated, anon;

-- 3. Owners update their place; minyanim too (replace_minyanim runs as the caller)
drop policy if exists "Managers update their place" on public.places;
create policy "Managers update their place" on public.places for update
  using (public.is_place_manager(id)) with check (public.is_place_manager(id));
drop policy if exists "Managers manage minyanim of their place" on public.minyanim;
create policy "Managers manage minyanim of their place" on public.minyanim for all
  using (public.is_place_manager(place_id)) with check (public.is_place_manager(place_id));

-- 4. Owner edit log
create table if not exists public.place_edits (
  id uuid primary key default gen_random_uuid(),
  place_id uuid not null references public.places(id) on delete cascade,
  user_id uuid references auth.users(id) on delete set null,
  changes jsonb not null, -- { column: [old, new] }, or { minyanim: [old schedule, new schedule] }
  created_at timestamptz not null default now(),
  undone_at timestamptz
);
create index if not exists place_edits_recent on public.place_edits (created_at desc);
alter table public.place_edits enable row level security;
drop policy if exists "Admins manage place edits" on public.place_edits;
create policy "Admins manage place edits" on public.place_edits for all using (public.is_admin()) with check (public.is_admin());

-- What an owner may change (plus bookkeeping columns that change on their own)
create or replace function public.owner_editable_columns() returns text[] language sql immutable as $$
  select array['name_en', 'name_he', 'phone', 'website', 'email', 'hours_of_operation', 'shabbat_meals',
               'directions_parking', 'accessibility_info', 'price_info', 'pricing_type', 'price_amount',
               'price_currency', 'price_notes', 'contact_person', 'contact_organization', 'social_media',
               'amenities', 'nusach', 'mikvah_type', 'food_types', 'is_operational']
$$;

-- 5. Guard + log. Admins, server scripts (no user) and a submitter's own pending place are not limited.
create or replace function public.places_owner_guard() returns trigger
language plpgsql security definer set search_path = public as $$
declare
  -- bookkeeping: change on their own (location is generated from latitude/longitude, which owners can't change)
  auto text[] := array['updated_at', 'last_verified_at', 'verification_count', 'location'];
  free text[] := owner_editable_columns() || auto;
  k text;
  diff jsonb := '{}'::jsonb;
  o jsonb := to_jsonb(old);
  n jsonb := to_jsonb(new);
begin
  if auth.uid() is null or is_admin() then return new; end if;
  if old.status = 'pending' and old.submitted_by = auth.uid() then return new; end if;
  if not is_place_manager(old.id) then return new; end if; -- other paths (e.g. the Verify counter) are not owner edits

  for k in select jsonb_object_keys(n) loop
    if (o -> k) is distinct from (n -> k) then
      if not (k = any(free)) then
        raise exception 'Owners cannot change %: please use Suggest Edit', k using errcode = '42501';
      end if;
      if not (k = any(auto)) then
        diff := diff || jsonb_build_object(k, jsonb_build_array(o -> k, n -> k));
      end if;
    end if;
  end loop;
  if diff <> '{}'::jsonb then
    insert into place_edits (place_id, user_id, changes) values (old.id, auth.uid(), diff);
  end if;
  return new;
end $$;
drop trigger if exists places_owner_guard on public.places;
create trigger places_owner_guard before update on public.places
  for each row execute function public.places_owner_guard();

-- 6. replace_minyanim logs an owner's schedule change (old and new) so it can be undone
create or replace function public.replace_minyanim(p_place uuid, p_schedule jsonb)
returns void language plpgsql security invoker set search_path = public as $f$
declare before jsonb;
begin
  select coalesce(jsonb_agg(jsonb_build_object(
           'prayer', prayer, 'days', days, 'time_type', time_type, 'fixed_time', fixed_time, 'zman', zman,
           'offset_minutes', offset_minutes, 'notes', notes) order by sort), '[]'::jsonb)
    into before from minyanim where place_id = p_place;

  delete from minyanim where place_id = p_place;
  insert into minyanim (place_id, prayer, days, time_type, fixed_time, zman, offset_minutes, notes, sort)
  select p_place,
         r->>'prayer',
         array(select jsonb_array_elements_text(r->'days'))::smallint[],
         coalesce(r->>'time_type', 'fixed'),
         nullif(r->>'fixed_time', '')::time,
         nullif(r->>'zman', ''),
         coalesce((r->>'offset_minutes')::int, 0),
         nullif(r->>'notes', ''),
         ord::int
  from jsonb_array_elements(coalesce(p_schedule, '[]'::jsonb)) with ordinality as t(r, ord);

  if auth.uid() is not null and not is_admin() and is_place_manager(p_place) then
    perform log_owner_minyanim(p_place, before, coalesce(p_schedule, '[]'::jsonb));
  end if;
end $f$;

create or replace function public.log_owner_minyanim(p_place uuid, p_before jsonb, p_after jsonb) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not is_place_manager(p_place) then raise exception 'not a manager of this place' using errcode = '42501'; end if;
  insert into place_edits (place_id, user_id, changes)
  values (p_place, auth.uid(), jsonb_build_object('minyanim', jsonb_build_array(p_before, p_after)));
end $$;
revoke execute on function public.log_owner_minyanim(uuid, jsonb, jsonb) from public, anon;
grant execute on function public.log_owner_minyanim(uuid, jsonb, jsonb) to authenticated;
