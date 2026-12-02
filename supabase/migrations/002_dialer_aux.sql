-- Apply AFTER schema.sql (also safe as a one-time upgrade of the original database).
begin;
create table public.dialer_settings (
 singleton boolean primary key default true check(singleton),
 next_call_delay_seconds integer not null default 10 check(next_call_delay_seconds between 1 and 300),
 updated_at timestamptz not null default now()
);
insert into public.dialer_settings(singleton) values(true);
create table public.aux_sessions (
 id uuid primary key default gen_random_uuid(),
 agent_id uuid not null references public.profiles(id),
 reason text not null check(reason in ('break','lunch','bio_break')),
 started_at timestamptz not null default now(),
 ended_at timestamptz check(ended_at>=started_at)
);
create unique index aux_one_open_per_agent on public.aux_sessions(agent_id) where ended_at is null;
create index aux_agent_started on public.aux_sessions(agent_id,started_at);
alter table public.dialer_settings enable row level security;
alter table public.aux_sessions enable row level security;
revoke all on public.dialer_settings,public.aux_sessions from anon,authenticated;
create function public.get_dialer_state() returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare result jsonb;
begin
 if not (public.is_admin() or public.is_agent()) then raise exception 'Active account required'; end if;
 select jsonb_build_object('delay_seconds',s.next_call_delay_seconds,'aux_reason',a.reason,'aux_started_at',a.started_at,'aux_elapsed_seconds',case when a.started_at is null then 0 else greatest(0,floor(extract(epoch from (now()-a.started_at)))) end)
 into result from public.dialer_settings s left join public.aux_sessions a on a.agent_id=auth.uid() and a.ended_at is null where s.singleton;
 return result;
end $$;
create function public.set_dialer_delay(p_seconds integer) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not public.is_admin() then raise exception 'Admin required'; end if;
 if p_seconds is null or p_seconds not between 1 and 300 then raise exception 'Delay must be 1 to 300 seconds'; end if;
 update public.dialer_settings set next_call_delay_seconds=p_seconds,updated_at=now() where singleton;
 return public.get_dialer_state();
end $$;
create function public.set_agent_aux(p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare current_reason text;
begin
 if not public.is_agent() then raise exception 'Active agent required'; end if;
 if p_reason is not null and p_reason not in ('break','lunch','bio_break') then raise exception 'Invalid AUX reason'; end if;
 perform 1 from public.profiles where id=auth.uid() for update;
 select reason into current_reason from public.aux_sessions where agent_id=auth.uid() and ended_at is null;
 if current_reason is not distinct from p_reason then return public.get_dialer_state(); end if;
 update public.aux_sessions set ended_at=greatest(clock_timestamp(),started_at) where agent_id=auth.uid() and ended_at is null;
 if p_reason is not null then insert into public.aux_sessions(agent_id,reason,started_at) values(auth.uid(),p_reason,clock_timestamp()); end if;
 return public.get_dialer_state();
end $$;
create function public.aux_stats() returns table(agent_id uuid,aux_reason text,aux_started_at timestamptz,break_seconds bigint,lunch_seconds bigint,bio_break_seconds bigint,total_aux_seconds bigint,today_aux_seconds bigint)
language sql stable security definer set search_path='' as $$
 select p.id, live.reason,live.started_at,
 coalesce(t.break_seconds,0),coalesce(t.lunch_seconds,0),coalesce(t.bio_break_seconds,0),coalesce(t.total_seconds,0),coalesce(t.today_seconds,0)
 from public.profiles p
 left join lateral (select a.reason,a.started_at from public.aux_sessions a where a.agent_id=p.id and a.ended_at is null) live on true
 left join lateral (select floor(sum(extract(epoch from (coalesce(a.ended_at,now())-a.started_at))) filter(where a.reason='break'))::bigint break_seconds,
 floor(sum(extract(epoch from (coalesce(a.ended_at,now())-a.started_at))) filter(where a.reason='lunch'))::bigint lunch_seconds,
 floor(sum(extract(epoch from (coalesce(a.ended_at,now())-a.started_at))) filter(where a.reason='bio_break'))::bigint bio_break_seconds,
 floor(sum(extract(epoch from (coalesce(a.ended_at,now())-a.started_at))))::bigint total_seconds,
 floor(sum(greatest(0,extract(epoch from (coalesce(a.ended_at,now())-greatest(a.started_at,date_trunc('day',now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'))))))::bigint today_seconds
 from public.aux_sessions a where a.agent_id=p.id) t on true
 where p.role='agent' and (public.is_admin() or (public.is_agent() and p.id=auth.uid()));
$$;
revoke execute on function public.get_dialer_state(),public.set_dialer_delay(integer),public.set_agent_aux(text),public.aux_stats() from public,anon;
grant execute on function public.get_dialer_state(),public.set_dialer_delay(integer),public.set_agent_aux(text),public.aux_stats() to authenticated;
commit;
