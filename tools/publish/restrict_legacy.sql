-- Run inside the caller's transaction only. Preserve existing SELECT and admin DELETE policies.
set local lock_timeout = '4s';
revoke insert, update, delete, truncate, references, trigger on table
    public.direction_stops, public.line_directions, public.line_timings,
    public.map_track_bends, public.metro_lines, public.neighbour_signal_station_map,
    public.signal_station_map, public.stations, public.timetable_pattern_stops,
    public.timetable_patterns, public.timetable_trips, public.track_points
from anon, authenticated;

-- Upload authorization is migrated separately, after the new admin client is ready.
revoke update, truncate, references, trigger on table public.phone_uploads from anon, authenticated;
revoke delete, select on table public.phone_uploads from anon;
