-- ============================================================================
-- Демо-брони за последние 14 дней — панель «Статистика» у location_admin.
-- Запуск: Supabase → SQL Editor → Run (postgres / service role).
--
-- ПЕРЕД ЗАПУСКОМ:
--   1) Выполните seed_demo_locations.sql (локации a1000000-…).
--   2) Замените client1_id / client2_id на реальные UUID клиентов из auth.users.
--   3) При необходимости сдвиньте anchor_date (по умолчанию CURRENT_DATE).
--
-- Повторный запуск удаляет старые demo-брони (id начинается с b2000000-).
-- Статистика в приложении:
--   • загрузка комнат / часы — active, starts_at за период «Глубина, дней» (14);
--   • выручка — только payment_status = 'paid';
--   • «Ожидают оплаты» — pending по вашим локациям.
-- ============================================================================

CREATE TEMP TABLE IF NOT EXISTS _bookings_seed_cfg (
  client1_id  uuid NOT NULL,
  client2_id  uuid NOT NULL,
  anchor_date date NOT NULL DEFAULT CURRENT_DATE
);

TRUNCATE _bookings_seed_cfg;

INSERT INTO _bookings_seed_cfg (client1_id, client2_id, anchor_date) VALUES (
  '0acca92b-0f81-4a49-8f04-67e0b7cc7d15'::uuid,  -- ← основной тестовый клиент
  '166aec61-0403-4250-843a-09f1d4d97ec8'::uuid,  -- ← второй клиент
  CURRENT_DATE                                      -- ← «сегодня» для окна 14 дней
);

DO $$
DECLARE
  c1 uuid;
  c2 uuid;
BEGIN
  SELECT client1_id, client2_id INTO c1, c2 FROM _bookings_seed_cfg LIMIT 1;
  IF NOT EXISTS (SELECT 1 FROM public.users WHERE id = c1) THEN
    RAISE EXCEPTION 'client1_id % не найден в public.users', c1;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.users WHERE id = c2) THEN
    RAISE EXCEPTION 'client2_id % не найден в public.users', c2;
  END IF;
END $$;

BEGIN;

DELETE FROM public.bookings
WHERE id::text LIKE 'b2000000-%';

WITH cfg AS (
  SELECT client1_id, client2_id, anchor_date
  FROM _bookings_seed_cfg
  LIMIT 1
),
-- day_offset: 0 = anchor_date, 13 = 14 дней назад
plan AS (
  SELECT * FROM (VALUES
    -- day_off, loc_id (demo), room_name, start_utc_h, dur_h, client_n, pay_status
    (13, 'a1000000-0001-4000-8000-000000000001'::uuid, 'Опенспейс «Центр»',     8,  3, 1, 'paid'),
    (13, 'a1000000-0001-4000-8000-000000000002'::uuid, 'Переговорная Нёман',    10, 2, 2, 'paid'),
    (12, 'a1000000-0001-4000-8000-000000000003'::uuid, 'Weekend Hall',          7,  4, 1, 'pending'),
    (12, 'a1000000-0001-4000-8000-000000000005'::uuid, 'Tech Lab',              9,  5, 1, 'paid'),
    (11, 'a1000000-0001-4000-8000-000000000004'::uuid, 'Loft Room',             6,  2, 2, 'paid'),
    (11, 'a1000000-0001-4000-8000-000000000006'::uuid, 'Focus Room',            8,  3, 1, 'pending'),
    (10, 'a1000000-0001-4000-8000-000000000007'::uuid, 'Startup Open',          7,  4, 2, 'paid'),
    (10, 'a1000000-0001-4000-8000-000000000008'::uuid, 'Boardroom',             10, 3, 1, 'paid'),
    ( 9, 'a1000000-0001-4000-8000-00000000000a'::uuid, 'River Open',            8,  4, 2, 'pending'),
    ( 9, 'a1000000-0001-4000-8000-000000000001'::uuid, 'Переговорная A',        11, 2, 1, 'paid'),
    ( 8, 'a1000000-0001-4000-8000-000000000003'::uuid, 'Weekend Hall',          8,  6, 1, 'paid'),
    ( 8, 'a1000000-0001-4000-8000-000000000005'::uuid, 'Call Box',              12, 2, 2, 'pending'),
    ( 7, 'a1000000-0001-4000-8000-000000000006'::uuid, 'Focus Room',            7,  4, 1, 'paid'),
    ( 7, 'a1000000-0001-4000-8000-00000000000a'::uuid, 'River Meet',            9,  3, 2, 'paid'),
    ( 6, 'a1000000-0001-4000-8000-000000000002'::uuid, 'Переговорная Нёман',    8,  3, 1, 'pending'),
    ( 6, 'a1000000-0001-4000-8000-000000000004'::uuid, 'Loft Room',             5,  2, 2, 'paid'),
    ( 5, 'a1000000-0001-4000-8000-000000000001'::uuid, 'Опенспейс «Центр»',     9,  4, 1, 'paid'),
    ( 5, 'a1000000-0001-4000-8000-000000000007'::uuid, 'Startup Open',          10, 3, 2, 'pending'),
    ( 4, 'a1000000-0001-4000-8000-000000000005'::uuid, 'Tech Lab',              8,  6, 1, 'paid'),
    ( 4, 'a1000000-0001-4000-8000-000000000008'::uuid, 'Boardroom',             7,  5, 2, 'paid'),
    ( 3, 'a1000000-0001-4000-8000-000000000003'::uuid, 'Weekend Hall',          7,  3, 1, 'pending'),
    ( 3, 'a1000000-0001-4000-8000-000000000006'::uuid, 'Focus Room',            11, 2, 2, 'paid'),
    ( 2, 'a1000000-0001-4000-8000-00000000000a'::uuid, 'River Open',            6,  5, 1, 'paid'),
    ( 2, 'a1000000-0001-4000-8000-000000000001'::uuid, 'Переговорная A',        13, 2, 2, 'pending'),
    ( 1, 'a1000000-0001-4000-8000-000000000004'::uuid, 'Loft Room',             7,  3, 1, 'paid'),
    ( 1, 'a1000000-0001-4000-8000-000000000005'::uuid, 'Call Box',              10, 2, 2, 'paid'),
    ( 0, 'a1000000-0001-4000-8000-000000000002'::uuid, 'Переговорная Нёман',    9,  2, 1, 'pending'),
    ( 0, 'a1000000-0001-4000-8000-000000000007'::uuid, 'Startup Open',          8,  4, 2, 'paid'),
    ( 0, 'a1000000-0001-4000-8000-000000000008'::uuid, 'Boardroom',             11, 4, 1, 'paid'),
    -- доп. плотность в «середине» периода для графика по дням
    ( 6, 'a1000000-0001-4000-8000-000000000005'::uuid, 'Tech Lab',              14, 4, 2, 'paid'),
    ( 4, 'a1000000-0001-4000-8000-000000000003'::uuid, 'Weekend Hall',          14, 3, 1, 'paid'),
    ( 2, 'a1000000-0001-4000-8000-000000000006'::uuid, 'Focus Room',            13, 3, 1, 'pending'),
    ( 8, 'a1000000-0001-4000-8000-00000000000a'::uuid, 'River Meet',            14, 2, 2, 'paid')
  ) AS t(day_off, location_id, room_name, start_utc_h, dur_h, client_n, pay_status)
),
numbered AS (
  SELECT
    row_number() OVER (ORDER BY p.day_off DESC, p.location_id, p.room_name, p.start_utc_h) AS rn,
    p.*
  FROM plan p
),
resolved AS (
  SELECT
    n.*,
    cfg.anchor_date - n.day_off AS stat_date,
    CASE n.client_n WHEN 1 THEN cfg.client1_id ELSE cfg.client2_id END AS user_id,
    r.id AS room_id,
    l.owner_id AS location_owner_id,
    coalesce(r.price_hour_minor, l.price_hour_minor, 0) AS price_hour_minor,
    coalesce(r.currency, l.currency, 'BYN') AS currency
  FROM numbered n
  CROSS JOIN cfg
  INNER JOIN public.locations l ON l.id = n.location_id
  INNER JOIN public.rooms r ON r.location_id = l.id AND r.name = n.room_name
)
INSERT INTO public.bookings (
  id,
  user_id,
  location_id,
  room_id,
  seat_id,
  starts_at,
  ends_at,
  status,
  created_at,
  cancellation_reason,
  cancelled_at,
  team_id,
  payment_status,
  payment_confirmed_at,
  payment_confirmed_by,
  total_price_minor,
  currency,
  is_admin_block,
  admin_block_note
)
SELECT
  ('b2000000-' || lpad(to_hex(rn), 4, '0') || '-4000-8000-' || lpad(to_hex(rn * 17), 12, '0'))::uuid,
  user_id,
  location_id,
  room_id,
  NULL::uuid,
  (stat_date + make_interval(hours => start_utc_h)) AT TIME ZONE 'UTC',
  (stat_date + make_interval(hours => start_utc_h + dur_h)) AT TIME ZONE 'UTC',
  'active',
  ((stat_date - 1) + time '18:00:00') AT TIME ZONE 'UTC',
  NULL,
  NULL,
  NULL,
  pay_status,
  CASE
    WHEN pay_status = 'paid'
      THEN ((stat_date - 1) + time '19:30:00') AT TIME ZONE 'UTC'
    ELSE NULL
  END,
  CASE
    WHEN pay_status = 'paid' THEN location_owner_id
    ELSE NULL
  END,
  price_hour_minor * dur_h,
  currency,
  false,
  NULL
FROM resolved;

COMMIT;

-- Проверка: брони за 14 дней по demo-локациям
SELECT
  (b.starts_at AT TIME ZONE 'UTC')::date AS day,
  l.name AS location,
  r.name AS room,
  b.payment_status,
  round(extract(epoch FROM (b.ends_at - b.starts_at)) / 3600.0, 1) AS hours,
  b.total_price_minor,
  b.currency
FROM public.bookings b
JOIN public.rooms r ON r.id = b.room_id
JOIN public.locations l ON l.id = b.location_id
WHERE b.id::text LIKE 'b2000000-%'
ORDER BY day, l.name, r.name;
