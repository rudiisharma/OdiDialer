-- Run once in a fresh Supabase project using SQL Editor.
-- Then apply migrations/002_dialer_aux.sql for next-call timing and AUX.
create table public.profiles (
 id uuid primary key references auth.users(id) on delete restrict,
 name text not null, role text not null check(role in ('admin','agent')),
 active boolean not null default true
);
create table public.leads (
 id uuid primary key default gen_random_uuid(), business_name text not null check(length(business_name) between 1 and 200),
 phone text not null unique check(phone ~ '^\+[1-9][0-9]{7,14}$'), assigned_to uuid not null references public.profiles(id),
 assigned_at timestamptz not null default now(), status text not null default 'pending' check(status in ('pending','completed'))
);
create table public.call_events (
 id uuid primary key, lead_id uuid not null unique references public.leads(id), agent_id uuid not null references public.profiles(id),
 outcome text not null check(outcome in ('connected','not_connected')), duration_seconds integer not null check(duration_seconds between 0 and 86400),
 completed_at timestamptz not null default now()
);
create index leads_agent_status on public.leads(assigned_to,status,assigned_at);
create index events_agent_time on public.call_events(agent_id,completed_at);
alter table public.profiles enable row level security;
alter table public.leads enable row level security;
alter table public.call_events enable row level security;
create function public.is_admin() returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles where id=auth.uid() and role='admin' and active);
$$;
create function public.is_agent() returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles where id=auth.uid() and role='agent' and active);
$$;
create policy profiles_read on public.profiles for select to authenticated using (id=auth.uid() or public.is_admin());
create policy leads_read on public.leads for select to authenticated using (public.is_admin() or (public.is_agent() and assigned_to=auth.uid() and status='pending'));
create policy events_read on public.call_events for select to authenticated using (public.is_admin() or (public.is_agent() and agent_id=auth.uid()));
revoke all on public.profiles,public.leads,public.call_events from anon,authenticated;
grant select on public.profiles,public.leads,public.call_events to authenticated;
-- Single atomic operation: validate users, normalize/deduplicate, then round-robin only new rows.
create function public.allocate_leads(p_rows jsonb,p_users uuid[],p_authorized boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare ids uuid[]; n integer; inserted integer; rejected integer; total integer;
begin
 if not public.is_admin() then raise exception 'Admin required'; end if;
 if p_authorized is distinct from true then raise exception 'Authorized calling confirmation required'; end if;
 if p_rows is null or jsonb_typeof(p_rows)<>'array' then raise exception 'Rows must be an array'; end if;
 total:=jsonb_array_length(p_rows);
 if total<1 or total>10000 then raise exception 'Upload 1 to 10000 rows per batch'; end if;
 select array_agg(x order by first_pos) into ids from (select u x,min(ord) first_pos from unnest(p_users) with ordinality t(u,ord) group by u) s;
 n:=coalesce(cardinality(ids),0);
 if n=0 or (select count(*) from public.profiles where id=any(ids) and role='agent' and active)<>n then raise exception 'Select active agents only'; end if;
 -- Serializes imports so duplicates do not distort a batch allocation.
 perform pg_advisory_xact_lock(982174);
 with raw as (select ord, trim(coalesce(v->>'business_name','')) nm, regexp_replace(coalesce(v->>'phone',''),'[[:space:]().-]','','g') ph from jsonb_array_elements(p_rows) with ordinality t(v,ord)),
 norm as (select ord,nm,case when ph ~ '^[6-9][0-9]{9}$' then '+91'||ph when ph ~ '^91[6-9][0-9]{9}$' then '+'||ph when ph ~ '^0[6-9][0-9]{9}$' then '+91'||substr(ph,2) when ph ~ '^00[1-9][0-9]{7,14}$' then '+'||substr(ph,3) else ph end phone from raw),
 valid as (select distinct on(phone) ord,nm,phone from norm where length(nm) between 1 and 200 and phone ~ '^\+[1-9][0-9]{7,14}$' order by phone,ord),
 fresh as (select *,row_number() over(order by ord) as rn from valid v where not exists(select 1 from public.leads l where l.phone=v.phone))
 insert into public.leads(business_name,phone,assigned_to) select nm,phone,ids[((rn-1)%n+1)::integer] from fresh order by rn;
 get diagnostics inserted=row_count;
 rejected:=total-inserted;
 return jsonb_build_object('uploaded',total,'allocated',inserted,'skipped',rejected,'agents',n);
end $$;
create function public.finish_call(p_lead uuid,p_event uuid,p_outcome text,p_duration integer) returns jsonb
language plpgsql security definer set search_path='' as $$
declare l public.leads%rowtype; prior public.call_events%rowtype;
begin
 if not public.is_agent() then raise exception 'Active agent required'; end if;
 if p_event is null or p_outcome is null or p_outcome not in ('connected','not_connected') or p_duration is null or p_duration not between 0 and 86400 or (p_outcome='not_connected' and p_duration<>0) then raise exception 'Invalid call event'; end if;
 select * into l from public.leads where id=p_lead and assigned_to=auth.uid() for update;
 if not found then raise exception 'Lead not assigned'; end if;
 select * into prior from public.call_events where lead_id=l.id;
 if found then
  if prior.id=p_event and prior.agent_id=auth.uid() and prior.outcome=p_outcome and prior.duration_seconds=p_duration then return jsonb_build_object('ok',true,'duplicate',true); end if;
  raise exception 'Lead already completed';
 end if;
 if l.status<>'pending' then raise exception 'Lead not pending'; end if;
 insert into public.call_events(id,lead_id,agent_id,outcome,duration_seconds) values(p_event,l.id,auth.uid(),p_outcome,p_duration);
 update public.leads set status='completed' where id=l.id;
 return jsonb_build_object('ok',true);
end $$;
create function public.agent_stats() returns table(agent_id uuid,agent_name text,active boolean,assigned bigint,pending bigint,attempted bigint,connected bigint,not_connected bigint,talk_seconds bigint,today_attempted bigint)
language sql stable security definer set search_path='' as $$
 select p.id,p.name,p.active,coalesce(l.assigned,0),coalesce(l.pending,0),coalesce(c.attempted,0),coalesce(c.connected,0),coalesce(c.not_connected,0),coalesce(c.talk_seconds,0),coalesce(c.today_attempted,0)
 from public.profiles p
 left join lateral (select count(*) assigned,count(*) filter(where status='pending') pending from public.leads where assigned_to=p.id) l on true
 left join lateral (select count(*) attempted,count(*) filter(where outcome='connected') connected,count(*) filter(where outcome='not_connected') not_connected,coalesce(sum(duration_seconds),0) talk_seconds,count(*) filter(where (completed_at at time zone 'Asia/Kolkata')::date=(now() at time zone 'Asia/Kolkata')::date) today_attempted from public.call_events where call_events.agent_id=p.id) c on true
 where p.role='agent' and (public.is_admin() or (public.is_agent() and p.id=auth.uid())) order by p.name,p.id;
$$;
revoke execute on function public.is_admin(),public.is_agent(),public.allocate_leads(jsonb,uuid[],boolean),public.finish_call(uuid,uuid,text,integer),public.agent_stats() from public,anon;
grant execute on function public.is_admin(),public.is_agent(),public.allocate_leads(jsonb,uuid[],boolean),public.finish_call(uuid,uuid,text,integer),public.agent_stats() to authenticated;
