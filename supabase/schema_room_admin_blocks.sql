-- Ручные закрытия: записи в bookings с is_admin_block = true (по комнате, не по локации).
-- Выполнить в Supabase SQL Editor. Таблицу location_slot_blocks можно удалить после миграции.

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS is_admin_block boolean NOT NULL DEFAULT false;

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS admin_block_note text NULL;

COMMENT ON COLUMN public.bookings.is_admin_block IS
  'true — закрытие слота администратором (не клиентская бронь)';
COMMENT ON COLUMN public.bookings.admin_block_note IS
  'Комментарий администратора к закрытию (опционально)';

CREATE INDEX IF NOT EXISTS bookings_room_admin_block_idx
  ON public.bookings (room_id, starts_at)
  WHERE is_admin_block = true AND status = 'active' AND cancelled_at IS NULL;

-- Статистика: не учитывать закрытия администратора
CREATE OR REPLACE FUNCTION public.admin_stats_room_load(p_from date, p_to date)
RETURNS TABLE (
  stat_date date,
  room_id uuid,
  room_name text,
  location_id uuid,
  location_name text,
  booking_count bigint,
  total_hours numeric
)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = public
AS $$
  SELECT
    (b.starts_at AT TIME ZONE 'UTC')::date AS stat_date,
    r.id,
    r.name,
    l.id,
    l.name,
    count(*)::bigint,
    coalesce(sum(extract(epoch FROM (b.ends_at - b.starts_at)) / 3600.0), 0)::numeric
  FROM public.bookings b
  INNER JOIN public.rooms r ON r.id = b.room_id
  INNER JOIN public.locations l ON l.id = b.location_id
  WHERE l.owner_id = auth.uid()
    AND b.status = 'active'
    AND b.cancelled_at IS NULL
    AND b.is_admin_block = false
    AND (b.starts_at AT TIME ZONE 'UTC')::date >= p_from
    AND (b.starts_at AT TIME ZONE 'UTC')::date <= p_to
  GROUP BY 1, 2, 3, 4, 5
  ORDER BY stat_date, l.name, r.name;
$$;

CREATE OR REPLACE FUNCTION public.admin_stats_top_locations(p_limit int DEFAULT 10)
RETURNS TABLE (
  location_id uuid,
  location_name text,
  booking_count bigint
)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = public
AS $$
  SELECT
    l.id AS location_id,
    l.name AS location_name,
    count(b.id)::bigint AS booking_count
  FROM public.locations l
  LEFT JOIN public.rooms r ON r.location_id = l.id
  LEFT JOIN public.bookings b
    ON b.room_id = r.id
    AND b.status = 'active'
    AND b.cancelled_at IS NULL
    AND b.is_admin_block = false
  WHERE l.owner_id = auth.uid()
  GROUP BY l.id, l.name
  ORDER BY booking_count DESC, location_name
  LIMIT greatest(1, least(p_limit, 100));
$$;

-- RLS: клиент должен видеть все активные брони (включая is_admin_block) по опубликованным
-- локациям, иначе слоты в UI остаются свободными.
ALTER TABLE public.bookings ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS bookings_select_active_scheduling ON public.bookings;
CREATE POLICY bookings_select_active_scheduling ON public.bookings
  FOR SELECT
  USING (
    status = 'active'
    AND cancelled_at IS NULL
    AND EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = bookings.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

-- DROP TABLE IF EXISTS public.location_slot_blocks;
