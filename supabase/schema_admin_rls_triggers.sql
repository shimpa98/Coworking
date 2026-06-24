-- Админка: поля локаций, публикация, цены; серверная валидация броней; RPC статистики.
-- Выполнить в Supabase SQL Editor после базовых таблиц.

-- ═══════════════════════════════════════════════════════════════════════════
-- 1. Локации: публикация, тариф (копейки / минимальная единица), валюта, название тарифа
-- ═══════════════════════════════════════════════════════════════════════════
-- По умолчанию true, чтобы текущие строки остались в каталоге; новые из админки можно сохранять как false (черновик).
ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS is_published boolean NOT NULL DEFAULT true;

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS price_hour_minor integer;

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS currency text NOT NULL DEFAULT 'UAH';

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS tariff_name text;

COMMENT ON COLUMN public.locations.is_published IS 'false = черновик, скрыт из каталога для клиентов';
COMMENT ON COLUMN public.locations.price_hour_minor IS 'Цена за час в минимальных денежных единицах (копейки); NULL — не задано';
COMMENT ON COLUMN public.locations.tariff_name IS 'Краткое название тарифа для отображения';

-- Опционально: разово опубликовать старые локации:
-- UPDATE public.locations SET is_published = true WHERE your_condition;

-- ═══════════════════════════════════════════════════════════════════════════
-- 2. Ограничения на брони
-- ═══════════════════════════════════════════════════════════════════════════
ALTER TABLE public.bookings
  DROP CONSTRAINT IF EXISTS bookings_time_order_chk;

ALTER TABLE public.bookings
  ADD CONSTRAINT bookings_time_order_chk CHECK (ends_at > starts_at);

-- ═══════════════════════════════════════════════════════════════════════════
-- 3. Триггер: согласованность seat_id → room_id и room → location_id
-- ═══════════════════════════════════════════════════════════════════════════
CREATE OR REPLACE FUNCTION public.bookings_enforce_seat_room_location()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
  v_seat_room uuid;
  v_room_loc uuid;
BEGIN
  IF NEW.seat_id IS NOT NULL THEN
    SELECT s.room_id INTO v_seat_room FROM public.seats s WHERE s.id = NEW.seat_id;
    IF v_seat_room IS NULL THEN
      RAISE EXCEPTION 'bookings: seat_id % не найден', NEW.seat_id;
    END IF;
    IF NEW.room_id IS NOT NULL AND NEW.room_id <> v_seat_room THEN
      RAISE EXCEPTION 'bookings: room_id не совпадает с room_id места';
    END IF;
    NEW.room_id := v_seat_room;
  END IF;

  IF NEW.room_id IS NOT NULL THEN
    SELECT r.location_id INTO v_room_loc FROM public.rooms r WHERE r.id = NEW.room_id;
    IF v_room_loc IS NULL THEN
      RAISE EXCEPTION 'bookings: room_id % не найден', NEW.room_id;
    END IF;
    IF NEW.location_id IS NOT NULL AND NEW.location_id <> v_room_loc THEN
      RAISE EXCEPTION 'bookings: location_id не совпадает с локацией комнаты';
    END IF;
    NEW.location_id := v_room_loc;
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_bookings_seat_room_location ON public.bookings;
CREATE TRIGGER trg_bookings_seat_room_location
  BEFORE INSERT OR UPDATE OF seat_id, room_id, location_id ON public.bookings
  FOR EACH ROW
  EXECUTE FUNCTION public.bookings_enforce_seat_room_location();

-- ═══════════════════════════════════════════════════════════════════════════
-- 4. Триггер: пересечение активных броней
--    - для одного места (seat_id);
--    - для «целой комнаты» (room_id задан, seat_id NULL).
-- ═══════════════════════════════════════════════════════════════════════════
CREATE OR REPLACE FUNCTION public.bookings_enforce_no_overlap()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
  IF NEW.status IS DISTINCT FROM 'active' OR NEW.cancelled_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF NEW.seat_id IS NOT NULL THEN
    IF EXISTS (
      SELECT 1 FROM public.bookings o
      WHERE o.id IS DISTINCT FROM NEW.id
        AND o.seat_id = NEW.seat_id
        AND o.status = 'active'
        AND o.cancelled_at IS NULL
        AND o.starts_at < NEW.ends_at AND o.ends_at > NEW.starts_at
    ) THEN
      RAISE EXCEPTION 'bookings: пересечение по месту %', NEW.seat_id;
    END IF;
  END IF;

  IF NEW.room_id IS NOT NULL AND NEW.seat_id IS NULL THEN
    IF EXISTS (
      SELECT 1 FROM public.bookings o
      WHERE o.id IS DISTINCT FROM NEW.id
        AND o.room_id = NEW.room_id
        AND o.seat_id IS NULL
        AND o.status = 'active'
        AND o.cancelled_at IS NULL
        AND o.starts_at < NEW.ends_at AND o.ends_at > NEW.starts_at
    ) THEN
      RAISE EXCEPTION 'bookings: пересечение по комнате % (бронь целиком)', NEW.room_id;
    END IF;
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_bookings_no_overlap ON public.bookings;
CREATE TRIGGER trg_bookings_no_overlap
  BEFORE INSERT OR UPDATE OF starts_at, ends_at, status, seat_id, room_id, cancelled_at ON public.bookings
  FOR EACH ROW
  EXECUTE FUNCTION public.bookings_enforce_no_overlap();
-- На старых версиях Postgres замените EXECUTE FUNCTION на EXECUTE PROCEDURE.

-- ═══════════════════════════════════════════════════════════════════════════
-- 5. Статистика для владельца локаций (RPC из приложения)
-- ═══════════════════════════════════════════════════════════════════════════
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
    ON b.room_id = r.id AND b.status = 'active' AND b.cancelled_at IS NULL
  WHERE l.owner_id = auth.uid()
  GROUP BY l.id, l.name
  ORDER BY booking_count DESC, location_name
  LIMIT greatest(1, least(p_limit, 100));
$$;

GRANT EXECUTE ON FUNCTION public.admin_stats_room_load(date, date) TO authenticated;
GRANT EXECUTE ON FUNCTION public.admin_stats_top_locations(int) TO authenticated;
