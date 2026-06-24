-- Лимит недавних локаций на пользователя (таблица location_recent).
-- Запуск: Supabase → SQL Editor → Run (после schema_extensions.sql).
--
-- Хранится не больше 4 уникальных локаций на user_id; при новом touch
-- самые старые по last_visited_at удаляются автоматически.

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

-- Разовая очистка уже накопленных строк (если лимита раньше не было)
WITH ranked AS (
  SELECT
    user_id,
    location_id,
    ROW_NUMBER() OVER (
      PARTITION BY user_id
      ORDER BY last_visited_at DESC, location_id
    ) AS rn
  FROM public.location_recent
)
DELETE FROM public.location_recent lr
USING ranked r
WHERE lr.user_id = r.user_id
  AND lr.location_id = r.location_id
  AND r.rn > 4;

COMMENT ON TABLE public.location_recent IS
  'Недавно открытые локации; не более 4 на пользователя (триггер trg_trim_location_recent).';
