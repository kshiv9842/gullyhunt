-- GullyHunt: draft Supabase schema (Postgres + PostGIS).
-- Draft for agents to refine. Mirrors packages/hunt-engine/src/types.ts.

create extension if not exists postgis;

-- Players (1:1 with auth.users). MVP is 18+ only.
create table public.profiles (
  id uuid primary key references auth.users on delete cascade,
  display_name text not null,
  is_adult boolean not null default false,
  language text not null default 'hi' check (language in ('hi', 'en')),
  points integer not null default 0,
  level text not null default 'naya_khoji',
  created_at timestamptz not null default now()
);

create table public.spots (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  type text not null,                                   -- SpotType
  source text not null check (source in ('osm', 'spot_bank', 'crowd')),
  status text not null default 'candidate' check (status in ('candidate', 'verified', 'removed')),
  is_private boolean not null default false,
  is_religious boolean not null default false,
  religious_approved boolean not null default false,
  open_reports integer not null default 0,
  last_checkin_at timestamptz,
  checkin_count integer not null default 0,
  location geography(point, 4326) not null,
  osm_id text unique,
  created_by uuid references public.profiles,
  created_at timestamptz not null default now()
);
create index spots_location_idx on public.spots using gist (location);

create table public.hazards (
  id uuid primary key default gen_random_uuid(),
  kind text not null check (kind in ('highway', 'railway', 'water', 'other')),
  path geography(linestring, 4326) not null,
  osm_id text unique
);
create index hazards_path_idx on public.hazards using gist (path);

create table public.spot_reports (
  id uuid primary key default gen_random_uuid(),
  spot_id uuid not null references public.spots on delete cascade,
  reporter_id uuid not null references public.profiles,
  reason text not null check (reason in ('unsafe', 'not_found', 'private', 'other')),
  resolved boolean not null default false,
  created_at timestamptz not null default now(),
  unique (spot_id, reporter_id)
);

-- Crowd confirmations for candidate spots (2-3 within 30-50 m promote to verified).
create table public.spot_confirmations (
  spot_id uuid not null references public.spots on delete cascade,
  user_id uuid not null references public.profiles,
  label text not null,
  location geography(point, 4326) not null,
  created_at timestamptz not null default now(),
  primary key (spot_id, user_id)
);

create table public.teams (
  id uuid primary key default gen_random_uuid(),
  leader_id uuid not null references public.profiles,
  name text not null,
  join_code char(6) not null unique,
  created_at timestamptz not null default now()
);

create table public.team_members (
  team_id uuid not null references public.teams on delete cascade,
  user_id uuid not null references public.profiles,
  joined_at timestamptz not null default now(),
  primary key (team_id, user_id)
);

create table public.hunts (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references public.profiles,
  team_id uuid references public.teams,
  mode text not null check (mode in ('solo', 'team', 'daily')),
  difficulty text not null check (difficulty in ('easy', 'medium', 'hard')),
  seed text not null,
  start geography(point, 4326) not null,
  radius_used_m integer not null,
  total_m integer not null,
  relaxations text[] not null default '{}',
  started_at timestamptz not null default now(),
  finished_at timestamptz
);

create table public.hunt_stops (
  hunt_id uuid not null references public.hunts on delete cascade,
  stop_order smallint not null,
  kind text not null check (kind in ('spot', 'challenge')),
  spot_id uuid references public.spots,
  challenge_id text,
  hints_used smallint not null default 0,
  skipped boolean not null default false,
  completed_at timestamptz,
  points integer not null default 0,
  primary key (hunt_id, stop_order),
  check ((kind = 'spot' and spot_id is not null) or (kind = 'challenge' and challenge_id is not null))
);

-- Check-ins store the verification RESULT only. Photos are deleted after verification.
create table public.checkins (
  id uuid primary key default gen_random_uuid(),
  hunt_id uuid not null references public.hunts on delete cascade,
  stop_order smallint not null,
  user_id uuid not null references public.profiles,
  location geography(point, 4326) not null,
  verified boolean not null,
  verify_label text,
  created_at timestamptz not null default now()
);

-- Spots near a point, in the Hunt Engine's Spot shape (camelCase JSON).
create or replace function public.spots_near(lat double precision, lng double precision, radius_m integer)
returns setof jsonb
language sql stable as $$
  select jsonb_build_object(
    'id', s.id, 'name', s.name, 'type', s.type, 'source', s.source, 'status', s.status,
    'isPrivate', s.is_private, 'isReligious', s.is_religious, 'religiousApproved', s.religious_approved,
    'openReports', s.open_reports, 'lastCheckinAt', s.last_checkin_at, 'checkinCount', s.checkin_count,
    'lat', st_y(s.location::geometry), 'lng', st_x(s.location::geometry)
  )
  from public.spots s
  where s.status = 'verified'
    and st_dwithin(s.location, st_setsrid(st_makepoint(lng, lat), 4326)::geography, radius_m);
$$;

-- TODO (agents): RLS policies, hazards_near RPC, triggers keeping spots.open_reports
-- and checkin_count in sync, School Mode tables (schools, school_hunts, kid_teams).
