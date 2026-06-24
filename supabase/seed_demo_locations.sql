-- ============================================================================
-- Демо-данные: 10 локаций + комнаты для тестирования фильтров каталога.
-- Запуск: Supabase → SQL Editor → Run (service role / postgres).
--
-- ПЕРЕД ЗАПУСКОМ заполните блок «НАСТРОЙКИ» ниже (UUID двух админов).
-- Admin 1 — локации 1–5, Admin 2 — локации 6–10.
-- Повторный запуск удаляет старые demo-записи (id начинается с a1000000-).
-- ============================================================================

-- ── НАСТРОЙКИ (замените значения на свои) ──────────────────────────────────
CREATE TEMP TABLE IF NOT EXISTS _seed_cfg (
  admin1_id uuid NOT NULL,
  admin2_id uuid NOT NULL,
  currency  text NOT NULL DEFAULT 'BYN'
);

TRUNCATE _seed_cfg;

INSERT INTO _seed_cfg (admin1_id, admin2_id, currency) VALUES (
  '00000000-0000-0000-0000-000000000001'::uuid,  -- ← UUID 1-го админа (location_admin)
  '00000000-0000-0000-0000-000000000002'::uuid,  -- ← UUID 2-го админа (location_admin)
  'BYN'                                           -- ← валюта для всех demo-локаций
);

-- Проверка: оба пользователя должны существовать и быть location_admin
DO $$
DECLARE
  a1 uuid;
  a2 uuid;
BEGIN
  SELECT admin1_id, admin2_id INTO a1, a2 FROM _seed_cfg LIMIT 1;

  IF a1 = a2 THEN
    RAISE EXCEPTION 'admin1_id и admin2_id должны быть разными UUID';
  END IF;

  IF NOT EXISTS (SELECT 1 FROM public.users WHERE id = a1 AND role = 'location_admin') THEN
    RAISE EXCEPTION 'admin1_id % не найден в users или role <> location_admin', a1;
  END IF;

  IF NOT EXISTS (SELECT 1 FROM public.users WHERE id = a2 AND role = 'location_admin') THEN
    RAISE EXCEPTION 'admin2_id % не найден в users или role <> location_admin', a2;
  END IF;
END $$;

-- ── Удаление прежних demo-данных ───────────────────────────────────────────
BEGIN;

DELETE FROM public.seats
WHERE room_id IN (
  SELECT r.id FROM public.rooms r
  WHERE r.location_id IN (
    SELECT id FROM public.locations WHERE id::text LIKE 'a1000000-%'
  )
);

DELETE FROM public.rooms
WHERE location_id IN (SELECT id FROM public.locations WHERE id::text LIKE 'a1000000-%');

DELETE FROM public.locations
WHERE id::text LIKE 'a1000000-%';

-- ── Локации ─────────────────────────────────────────────────────────────────
WITH cfg AS (
  SELECT admin1_id, admin2_id, currency FROM _seed_cfg LIMIT 1
),
loc AS (
  INSERT INTO public.locations (
    id, name, city, address,
    short_description, full_description,
    owner_id, photo_url, is_published,
    price_hour_minor, currency, tariff_name,
    slot_duration_minutes,
    work_time_start, work_time_end, work_days_mask
  )
  SELECT
    v.id, v.name, v.city, v.address,
    v.short_description, v.full_description,
    CASE v.admin_num
      WHEN 1 THEN cfg.admin1_id
      ELSE cfg.admin2_id
    END,
    NULL,
    v.is_published,
    v.price_hour_minor,
    cfg.currency,
    v.tariff_name,
    v.slot_duration_minutes,
    v.work_time_start::time,
    v.work_time_end::time,
    v.work_days_mask
  FROM cfg
  CROSS JOIN (VALUES
    -- admin_num = 1 … 5 → Admin 1 | 6 … 10 → Admin 2
    (
      1, 'a1000000-0001-4000-8000-000000000001'::uuid,
      'Hub Минск Центр', 'Минск',
      '220030, г. Минск, пр-т Независимости, 95',
      'Коворкинг в центре с опенспейсом и переговорными.',
      'Пространство в бизнес-центре на проспекте Независимости: Wi‑Fi, кухня, принтер. 5 мин от ст. метро «Площадь Якуба Коласа».',
      true, 2500, 'Стандарт', 120, '08:00:00', '22:00:00', 127
    ),
    (
      1, 'a1000000-0001-4000-8000-000000000002'::uuid,
      'Нёман Workspace', 'Гродно',
      '230023, г. Гродно, ул. Ожешко, 18',
      'Тихий коворкинг для работы в будни.',
      'Двор исторического центра, рядом Нёман и парк Жilibera. Только пн–пт, переговорная на 6 человек.',
      true, 1800, 'Будни', 60, '09:00:00', '20:00:00', 31
    ),
    (
      1, 'a1000000-0001-4000-8000-000000000003'::uuid,
      'Берег Cowork', 'Брест',
      '224005, г. Брест, ул. Гоголя, 32',
      'Работаем только по выходным.',
      'Локация у сквера возле центра. Большой опенспейс, парковка у входа, кофе включён.',
      true, 2200, 'Weekend', 180, '10:00:00', '19:00:00', 96
    ),
    (
      1, 'a1000000-0001-4000-8000-000000000004'::uuid,
      'Vitebsk Loft', 'Витебск',
      '210029, г. Витебск, ул. Замковая, 7',
      'Ранние слоты с 07:00.',
      'Лофт у Замковой горы и Ратуши. Слоты по 30 минут — удобно для созвонов. Закрываемся в 15:00.',
      true, 1500, 'Early bird', 30, '07:00:00', '15:00:00', 127
    ),
    (
      1, 'a1000000-0001-4000-8000-000000000005'::uuid,
      'Гомель Tech Point', 'Гомель',
      '246050, г. Гомель, пр-т Ленина, 10, офис 412',
      'IT-пространство: вт–сб до 23:00.',
      'Центр города, рядом кафе и банки. Переговорные с мониторами, розетки на каждом месте.',
      true, 3500, 'Pro', 120, '11:00:00', '23:00:00', 62
    ),
    (
      2, 'a1000000-0001-4000-8000-000000000006'::uuid,
      'Mogilev Quiet Office', 'Могилёв',
      '212030, г. Могилёв, ул. Первомайская, 57',
      'Тихая зона, короткий рабочий день.',
      'Без фоновой музыки, мало проходных мест. Тариф «Pay as you go» — цена у администратора.',
      true, NULL, 'Pay as you go', 120, '09:00:00', '18:00:00', 31
    ),
    (
      2, 'a1000000-0001-4000-8000-000000000007'::uuid,
      'Baranovichi Start', 'Барановичи',
      '225409, г. Барановичи, ул. Советская, 84',
      'Стартап-пространство: пн, ср, пт.',
      'Коворкинг при бизнес-инкубаторе. Наставники и мероприятия для начинающих предпринимателей.',
      true, 1200, 'Startup', 90, '08:00:00', '17:00:00', 21
    ),
    (
      2, 'a1000000-0001-4000-8000-000000000008'::uuid,
      'Pinoffice Premium', 'Пинск',
      '225710, г. Пинск, ул. Ленина, 33',
      'Премиум с большими переговорными.',
      'Отделка business class, лаунж у центральной площади. Переговорная до 16 человек.',
      true, 5000, 'Premium', 120, '08:00:00', '22:00:00', 127
    ),
    (
      2, 'a1000000-0001-4000-8000-000000000009'::uuid,
      'Bobruisk Nest', 'Бобруйск',
      '213826, г. Бобруйск, ул. Минская, 144',
      'Черновик — не опубликована.',
      'Тест для админ-панели. Клиентам в каталоге не видна (is_published = false).',
      false, 2000, 'Draft', 60, '12:00:00', '21:00:00', 127
    ),
    (
      2, 'a1000000-0001-4000-8000-00000000000a'::uuid,
      'Минск Riverside', 'Минск',
      '220034, г. Минск, ул. Тимирязева, 65, корп. 1',
      'У набережной Свислочи: вт, чт, сб.',
      'Светлые окна, велопарковка. Второй объект в Минске — для проверки поиска по городу.',
      true, 2800, 'Riverside', 120, '08:00:00', '22:00:00', 42
    )
  ) AS v(
    admin_num, id, name, city, address,
    short_description, full_description,
    is_published, price_hour_minor, tariff_name,
    slot_duration_minutes, work_time_start, work_time_end, work_days_mask
  )
  RETURNING id, name, owner_id
)
INSERT INTO public.rooms (
  location_id, name, room_type, capacity, shape,
  length_m, width_m, seat_width_m, seat_depth_m, door_width_m,
  price_hour_minor, currency
)
SELECT
  r.location_id, r.name, r.room_type, r.capacity, r.shape::jsonb,
  r.length_m, r.width_m, 0.5, 0.5, 0.9,
  r.price_hour_minor,
  (SELECT currency FROM _seed_cfg LIMIT 1)
FROM (VALUES
  ('a1000000-0001-4000-8000-000000000001'::uuid, 'Опенспейс «Центр»', 'open_space', 12, '[[0,0],[14,0],[14,9],[0,9]]', 14, 9, 2500),
  ('a1000000-0001-4000-8000-000000000001'::uuid, 'Переговорная A', 'meeting_room', 6, '[[0,0],[5,0],[5,4],[0,4]]', 5, 4, 3200),

  ('a1000000-0001-4000-8000-000000000002'::uuid, 'Переговорная Нёман', 'meeting_room', 6, '[[0,0],[6,0],[6,4],[0,4]]', 6, 4, 1800),

  ('a1000000-0001-4000-8000-000000000003'::uuid, 'Weekend Hall', 'open_space', 20, '[[0,0],[18,0],[18,10],[0,10]]', 18, 10, 2200),

  ('a1000000-0001-4000-8000-000000000004'::uuid, 'Loft Room', 'meeting_room', 4, '[[0,0],[4,0],[4,3],[0,3]]', 4, 3, 1500),

  ('a1000000-0001-4000-8000-000000000005'::uuid, 'Tech Lab', 'open_space', 8, '[[0,0],[10,0],[10,7],[0,7]]', 10, 7, 3500),
  ('a1000000-0001-4000-8000-000000000005'::uuid, 'Call Box', 'meeting_room', 2, '[[0,0],[3,0],[3,3],[0,3]]', 3, 3, 3500),

  ('a1000000-0001-4000-8000-000000000006'::uuid, 'Focus Room', 'meeting_room', 2, '[[0,0],[3,0],[3,3],[0,3]]', 3, 3, NULL),

  ('a1000000-0001-4000-8000-000000000007'::uuid, 'Startup Open', 'open_space', 10, '[[0,0],[12,0],[12,8],[0,8]]', 12, 8, 1200),

  ('a1000000-0001-4000-8000-000000000008'::uuid, 'Boardroom', 'meeting_room', 16, '[[0,0],[8,0],[8,6],[0,6]]', 8, 6, 5000),

  ('a1000000-0001-4000-8000-000000000009'::uuid, 'Nest Draft', 'open_space', 6, '[[0,0],[8,0],[8,6],[0,6]]', 8, 6, 2000),

  ('a1000000-0001-4000-8000-00000000000a'::uuid, 'River Open', 'open_space', 14, '[[0,0],[15,0],[15,8],[0,8]]', 15, 8, 2800),
  ('a1000000-0001-4000-8000-00000000000a'::uuid, 'River Meet', 'meeting_room', 8, '[[0,0],[6,0],[6,5],[0,5]]', 6, 5, 3000)
) AS r(
  location_id, name, room_type, capacity, shape,
  length_m, width_m, price_hour_minor
);

COMMIT;

-- Итог (после успешного запуска):
SELECT l.name, l.city, l.address, u.email AS owner_email
FROM public.locations l
LEFT JOIN public.users u ON u.id = l.owner_id
WHERE l.id::text LIKE 'a1000000-%'
ORDER BY l.id;

-- Справка work_days_mask: 127=ежедн. | 31=пн–пт | 96=сб–вс | 62=вт–сб | 21=пн,ср,пт | 42=вт,чт,сб
