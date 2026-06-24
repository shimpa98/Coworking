-- Выполнить в Supabase SQL Editor (один раз).
-- Отмена брони, фото локации, избранное и недавние, RLS.

-- 1. Бронирования: причина отмены и время
ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS cancellation_reason TEXT;

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;

-- 2. Локации: публичный URL фото (из Storage или внешняя ссылка)
ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS photo_url TEXT;

-- 3. Избранные локации
CREATE TABLE IF NOT EXISTS public.location_favorites (
  user_id UUID NOT NULL REFERENCES public.users (id) ON DELETE CASCADE,
  location_id UUID NOT NULL REFERENCES public.locations (id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, location_id)
);

-- 4. Недавно открытые локации
CREATE TABLE IF NOT EXISTS public.location_recent (
  user_id UUID NOT NULL REFERENCES public.users (id) ON DELETE CASCADE,
  location_id UUID NOT NULL REFERENCES public.locations (id) ON DELETE CASCADE,
  last_visited_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, location_id)
);

-- RLS (подставьте свои правила при необходимости)
ALTER TABLE public.location_favorites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.location_recent ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "fav_all_own" ON public.location_favorites;
CREATE POLICY "fav_all_own" ON public.location_favorites
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "recent_all_own" ON public.location_recent;
CREATE POLICY "recent_all_own" ON public.location_recent
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

-- 4b. Не больше 4 недавних локаций на пользователя (см. schema_location_recent_limit.sql)
CREATE OR REPLACE FUNCTION public.trim_location_recent()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  max_recent constant int := 4;
BEGIN
  DELETE FROM public.location_recent lr
  WHERE lr.user_id = NEW.user_id
    AND lr.location_id IN (
      SELECT location_id
      FROM public.location_recent
      WHERE user_id = NEW.user_id
      ORDER BY last_visited_at DESC, location_id
      OFFSET max_recent
    );
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_trim_location_recent ON public.location_recent;
CREATE TRIGGER trg_trim_location_recent
  AFTER INSERT OR UPDATE ON public.location_recent
  FOR EACH ROW
  EXECUTE FUNCTION public.trim_location_recent();

-- 5. Отмена брони из приложения (PATCH своих строк)
-- Если на bookings уже включён RLS, добавьте политику UPDATE для владельца брони:
-- ALTER TABLE public.bookings ENABLE ROW LEVEL SECURITY;
-- DROP POLICY IF EXISTS "bookings_update_own" ON public.bookings;
-- CREATE POLICY "bookings_update_own" ON public.bookings
--   FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
