-- RLS: исполняемый SQL для Supabase SQL Editor.
--
-- ОПЦИОНАЛЬНО: для разработки и диплома можно этот файл НЕ запускать.
-- Приложение с anon key и PostgREST работает и без RLS (ограничения только на стороне клиента).
-- Для реального продакшена RLS настоятельно рекомендуется.
--
-- Перед запуском (если решите включить RLS): примените миграции
-- (schema_extensions, schema_team_collab, schema_admin_rls_triggers).
-- Политики идемпотентны: DROP POLICY IF EXISTS, затем CREATE.

-- ── users ───────────────────────────────────────────────────────────────────
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS users_select_self ON public.users;
CREATE POLICY users_select_self ON public.users
  FOR SELECT USING (id = auth.uid());

DROP POLICY IF EXISTS users_update_self ON public.users;
CREATE POLICY users_update_self ON public.users
  FOR UPDATE USING (id = auth.uid()) WITH CHECK (id = auth.uid());

DROP POLICY IF EXISTS users_insert_self ON public.users;
CREATE POLICY users_insert_self ON public.users
  FOR INSERT WITH CHECK (id = auth.uid());

-- ── locations ───────────────────────────────────────────────────────────────
ALTER TABLE public.locations ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS locations_select_published ON public.locations;
CREATE POLICY locations_select_published ON public.locations
  FOR SELECT USING (is_published = true OR owner_id = auth.uid());

DROP POLICY IF EXISTS locations_insert_owner ON public.locations;
CREATE POLICY locations_insert_owner ON public.locations
  FOR INSERT WITH CHECK (owner_id = auth.uid());

DROP POLICY IF EXISTS locations_update_owner ON public.locations;
CREATE POLICY locations_update_owner ON public.locations
  FOR UPDATE USING (owner_id = auth.uid()) WITH CHECK (owner_id = auth.uid());

DROP POLICY IF EXISTS locations_delete_owner ON public.locations;
CREATE POLICY locations_delete_owner ON public.locations
  FOR DELETE USING (owner_id = auth.uid());

-- ── rooms ───────────────────────────────────────────────────────────────────
ALTER TABLE public.rooms ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rooms_select_visible ON public.rooms;
CREATE POLICY rooms_select_visible ON public.rooms
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

DROP POLICY IF EXISTS rooms_all_owner ON public.rooms;
CREATE POLICY rooms_all_owner ON public.rooms
  FOR ALL USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id AND l.owner_id = auth.uid()
    )
  ) WITH CHECK (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id AND l.owner_id = auth.uid()
    )
  );

-- ── seats ─────────────────────────────────────────────────────────────────────
ALTER TABLE public.seats ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS seats_select_visible ON public.seats;
CREATE POLICY seats_select_visible ON public.seats
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

DROP POLICY IF EXISTS seats_all_owner ON public.seats;
CREATE POLICY seats_all_owner ON public.seats
  FOR ALL USING (
    EXISTS (
      SELECT 1 FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id AND l.owner_id = auth.uid()
    )
  ) WITH CHECK (
    EXISTS (
      SELECT 1 FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id AND l.owner_id = auth.uid()
    )
  );

-- ── bookings (нужна колонка team_id из schema_team_collab для SELECT по команде) ──
ALTER TABLE public.bookings ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS bookings_insert_self ON public.bookings;
CREATE POLICY bookings_insert_self ON public.bookings
  FOR INSERT WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS bookings_select_own_or_team ON public.bookings;
CREATE POLICY bookings_select_own_or_team ON public.bookings
  FOR SELECT USING (
    user_id = auth.uid()
    OR (
      team_id IS NOT NULL
      AND EXISTS (
        SELECT 1 FROM public.team_members tm
        WHERE tm.team_id = bookings.team_id AND tm.user_id = auth.uid()
      )
    )
  );

DROP POLICY IF EXISTS bookings_update_own_cancel ON public.bookings;
CREATE POLICY bookings_update_own_cancel ON public.bookings
  FOR UPDATE
  USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS bookings_update_team_owner_admin ON public.bookings;
CREATE POLICY bookings_update_team_owner_admin ON public.bookings
  FOR UPDATE
  USING (
    team_id IS NOT NULL
    AND EXISTS (
      SELECT 1 FROM public.team_members tm
      WHERE tm.team_id = bookings.team_id
        AND tm.user_id = auth.uid()
        AND tm.role IN ('owner', 'admin')
    )
  )
  WITH CHECK (
    team_id IS NOT NULL
    AND EXISTS (
      SELECT 1 FROM public.team_members tm
      WHERE tm.team_id = bookings.team_id
        AND tm.user_id = auth.uid()
        AND tm.role IN ('owner', 'admin')
    )
  );

-- Владелец локации видит все брони по своим локациям (для ручного подтверждения оплаты).
DROP POLICY IF EXISTS bookings_select_location_owner ON public.bookings;
CREATE POLICY bookings_select_location_owner ON public.bookings
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = bookings.location_id AND l.owner_id = auth.uid()
    )
  );

-- Занятость слотов: любой авторизованный пользователь видит активные брони
-- (включая закрытия администратора) по опубликованным локациям.
DROP POLICY IF EXISTS bookings_select_active_scheduling ON public.bookings;
CREATE POLICY bookings_select_active_scheduling ON public.bookings
  FOR SELECT
  USING (
    status = 'active'
    AND cancelled_at IS NULL
    AND EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = bookings.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );
