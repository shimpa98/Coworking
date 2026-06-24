-- Расписание локации: рабочие часы, шаг слота.
-- Ручные закрытия — см. schema_room_admin_blocks.sql (записи в bookings, is_admin_block).
-- Таблица location_slot_blocks ниже устарела; не создавайте её в новых установках.
-- Выполнить в Supabase SQL Editor после schema_admin_rls_triggers.sql (или когда таблица locations уже есть).

-- 1) Поля на locations
ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS slot_duration_minutes integer NOT NULL DEFAULT 120;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint WHERE conname = 'locations_slot_duration_chk'
  ) THEN
    ALTER TABLE public.locations
      ADD CONSTRAINT locations_slot_duration_chk
      CHECK (slot_duration_minutes >= 15 AND slot_duration_minutes <= 480);
  END IF;
END $$;

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS work_time_start time NOT NULL DEFAULT TIME '08:00';

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS work_time_end time NOT NULL DEFAULT TIME '22:00';

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint WHERE conname = 'locations_work_time_chk'
  ) THEN
    ALTER TABLE public.locations
      ADD CONSTRAINT locations_work_time_chk
      CHECK (work_time_end > work_time_start);
  END IF;
END $$;

COMMENT ON COLUMN public.locations.slot_duration_minutes IS 'Длительность одного слота бронирования в минутах (15–480)';
COMMENT ON COLUMN public.locations.work_time_start IS 'Начало рабочего окна локации (одинаково для всех дней недели)';
COMMENT ON COLUMN public.locations.work_time_end IS 'Конец рабочего окна локации (не включительно в последний слот — см. приложение)';

-- 2) Ручные закрытия: дата + интервал времени в тот же день
CREATE TABLE IF NOT EXISTS public.location_slot_blocks (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  location_id uuid NOT NULL REFERENCES public.locations (id) ON DELETE CASCADE,
  block_date date NOT NULL,
  start_time time NOT NULL,
  end_time time NOT NULL,
  CONSTRAINT location_slot_blocks_time_chk CHECK (end_time > start_time)
);

CREATE INDEX IF NOT EXISTS location_slot_blocks_loc_date_idx
  ON public.location_slot_blocks (location_id, block_date);

-- 3) RLS
ALTER TABLE public.location_slot_blocks ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS location_slot_blocks_select_visible ON public.location_slot_blocks;
CREATE POLICY location_slot_blocks_select_visible ON public.location_slot_blocks
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = location_slot_blocks.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

DROP POLICY IF EXISTS location_slot_blocks_all_owner ON public.location_slot_blocks;
CREATE POLICY location_slot_blocks_all_owner ON public.location_slot_blocks
  FOR ALL
  USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = location_slot_blocks.location_id AND l.owner_id = auth.uid()
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = location_slot_blocks.location_id AND l.owner_id = auth.uid()
    )
  );
