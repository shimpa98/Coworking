-- Единый файл RLS-политик для всех таблиц приложения.
-- Запускать в Supabase SQL Editor ПОСЛЕ миграций:
-- schema_extensions.sql, schema_team_collab.sql, schema_admin_rls_triggers.sql,
-- schema_payment_manual.sql, schema_booking_price.sql, schema_room_price.sql
--
-- Политики идемпотентны: DROP POLICY IF EXISTS + CREATE POLICY.

-- ──────────────────────────────────────────────────────────────────────────────
-- users
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.users ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS users_select_authenticated ON public.users;
CREATE POLICY users_select_authenticated ON public.users
  FOR SELECT USING (auth.uid() IS NOT NULL);

DROP POLICY IF EXISTS users_update_self ON public.users;
CREATE POLICY users_update_self ON public.users
  FOR UPDATE USING (id = auth.uid()) WITH CHECK (id = auth.uid());

DROP POLICY IF EXISTS users_insert_self ON public.users;
CREATE POLICY users_insert_self ON public.users
  FOR INSERT WITH CHECK (id = auth.uid());

-- ──────────────────────────────────────────────────────────────────────────────
-- locations
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.locations ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS locations_select_published_or_owner ON public.locations;
CREATE POLICY locations_select_published_or_owner ON public.locations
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

-- ──────────────────────────────────────────────────────────────────────────────
-- rooms
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.rooms ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rooms_select_visible ON public.rooms;
CREATE POLICY rooms_select_visible ON public.rooms
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = rooms.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

DROP POLICY IF EXISTS rooms_all_owner ON public.rooms;
CREATE POLICY rooms_all_owner ON public.rooms
  FOR ALL
  USING (
    EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = rooms.location_id
        AND l.owner_id = auth.uid()
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = rooms.location_id
        AND l.owner_id = auth.uid()
    )
  );

-- ──────────────────────────────────────────────────────────────────────────────
-- seats
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.seats ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS seats_select_visible ON public.seats;
CREATE POLICY seats_select_visible ON public.seats
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

DROP POLICY IF EXISTS seats_all_owner ON public.seats;
CREATE POLICY seats_all_owner ON public.seats
  FOR ALL
  USING (
    EXISTS (
      SELECT 1
      FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id
        AND l.owner_id = auth.uid()
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.rooms r
      JOIN public.locations l ON l.id = r.location_id
      WHERE r.id = seats.room_id
        AND l.owner_id = auth.uid()
    )
  );

-- ──────────────────────────────────────────────────────────────────────────────
-- bookings
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.bookings ENABLE ROW LEVEL SECURITY;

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
        SELECT 1
        FROM public.team_members tm
        WHERE tm.team_id = bookings.team_id
          AND tm.user_id = auth.uid()
      )
    )
  );

DROP POLICY IF EXISTS bookings_select_location_owner ON public.bookings;
CREATE POLICY bookings_select_location_owner ON public.bookings
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = bookings.location_id
        AND l.owner_id = auth.uid()
    )
  );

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

DROP POLICY IF EXISTS bookings_update_own ON public.bookings;
CREATE POLICY bookings_update_own ON public.bookings
  FOR UPDATE USING (user_id = auth.uid()) WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS bookings_update_team_owner_admin ON public.bookings;
CREATE POLICY bookings_update_team_owner_admin ON public.bookings
  FOR UPDATE
  USING (
    team_id IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = bookings.team_id
        AND tm.user_id = auth.uid()
        AND tm.role IN ('owner', 'admin')
    )
  )
  WITH CHECK (
    team_id IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = bookings.team_id
        AND tm.user_id = auth.uid()
        AND tm.role IN ('owner', 'admin')
    )
  );

DROP POLICY IF EXISTS bookings_delete_own ON public.bookings;
CREATE POLICY bookings_delete_own ON public.bookings
  FOR DELETE USING (user_id = auth.uid());

DROP POLICY IF EXISTS bookings_delete_location_owner ON public.bookings;
CREATE POLICY bookings_delete_location_owner ON public.bookings
  FOR DELETE USING (
    EXISTS (
      SELECT 1
      FROM public.locations l
      WHERE l.id = bookings.location_id
        AND l.owner_id = auth.uid()
    )
  );

-- ──────────────────────────────────────────────────────────────────────────────
-- location_favorites
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.location_favorites ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS fav_all_own ON public.location_favorites;
CREATE POLICY fav_all_own ON public.location_favorites
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

-- ──────────────────────────────────────────────────────────────────────────────
-- location_recent
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.location_recent ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS recent_all_own ON public.location_recent;
CREATE POLICY recent_all_own ON public.location_recent
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

-- ──────────────────────────────────────────────────────────────────────────────
-- teams
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.teams ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS teams_select_member ON public.teams;
CREATE POLICY teams_select_member ON public.teams
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = teams.id
        AND tm.user_id = auth.uid()
    )
  );

-- Владелец видит команду до появления строки в team_members (иначе цикл при создании).
DROP POLICY IF EXISTS teams_select_owner ON public.teams;
CREATE POLICY teams_select_owner ON public.teams
  FOR SELECT USING (owner_id = auth.uid());

DROP POLICY IF EXISTS teams_insert_owner ON public.teams;
CREATE POLICY teams_insert_owner ON public.teams
  FOR INSERT WITH CHECK (owner_id = auth.uid());

DROP POLICY IF EXISTS teams_update_owner ON public.teams;
CREATE POLICY teams_update_owner ON public.teams
  FOR UPDATE USING (owner_id = auth.uid()) WITH CHECK (owner_id = auth.uid());

DROP POLICY IF EXISTS teams_delete_owner ON public.teams;
CREATE POLICY teams_delete_owner ON public.teams
  FOR DELETE USING (owner_id = auth.uid());

-- ──────────────────────────────────────────────────────────────────────────────
-- team_members
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.team_members ENABLE ROW LEVEL SECURITY;

-- Участник видит все строки team_members своих команд (чтение обходит RLS).
CREATE OR REPLACE FUNCTION public.auth_is_member_of_team(p_team_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.team_members tm
    WHERE tm.team_id = p_team_id
      AND tm.user_id = auth.uid()
  );
$$;

REVOKE ALL ON FUNCTION public.auth_is_member_of_team(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.auth_is_member_of_team(uuid) TO authenticated;

DROP POLICY IF EXISTS team_members_select_team ON public.team_members;
CREATE POLICY team_members_select_team ON public.team_members
  FOR SELECT USING (public.auth_is_member_of_team(team_members.team_id));

-- Проверка прав менеджера команды без рекурсии RLS в policy.
-- SECURITY DEFINER позволяет функции читать team_members независимо от RLS вызывающей роли.
CREATE OR REPLACE FUNCTION public.is_team_members_manager(p_team_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.team_members tm
    WHERE tm.team_id = p_team_id
      AND tm.user_id = auth.uid()
      AND (tm.can_manage_members = true OR tm.role = 'owner')
  );
$$;

REVOKE ALL ON FUNCTION public.is_team_members_manager(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.is_team_members_manager(uuid) TO authenticated;

DROP POLICY IF EXISTS team_members_insert_managers ON public.team_members;
CREATE POLICY team_members_insert_managers ON public.team_members
  FOR INSERT WITH CHECK (public.is_team_members_manager(team_members.team_id));

-- Первый участник (владелец) после INSERT в teams: менеджер ещё не в team_members — отдельное правило.
DROP POLICY IF EXISTS team_members_insert_owner_self ON public.team_members;
CREATE POLICY team_members_insert_owner_self ON public.team_members
  FOR INSERT WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
      SELECT 1
      FROM public.teams t
      WHERE t.id = team_members.team_id
        AND t.owner_id = auth.uid()
    )
  );

DROP POLICY IF EXISTS team_members_update_managers ON public.team_members;
CREATE POLICY team_members_update_managers ON public.team_members
  FOR UPDATE
  USING (public.is_team_members_manager(team_members.team_id))
  WITH CHECK (public.is_team_members_manager(team_members.team_id));

DROP POLICY IF EXISTS team_members_delete_managers ON public.team_members;
CREATE POLICY team_members_delete_managers ON public.team_members
  FOR DELETE USING (public.is_team_members_manager(team_members.team_id));

-- ──────────────────────────────────────────────────────────────────────────────
-- tasks
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.tasks ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS tasks_select_team ON public.tasks;
CREATE POLICY tasks_select_team ON public.tasks
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = tasks.team_id
        AND tm.user_id = auth.uid()
    )
  );

DROP POLICY IF EXISTS tasks_insert_managers ON public.tasks;
CREATE POLICY tasks_insert_managers ON public.tasks
  FOR INSERT WITH CHECK (
    creator_id = auth.uid()
    AND EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = tasks.team_id
        AND tm.user_id = auth.uid()
        AND (tm.can_manage_tasks = true OR tm.role = 'owner')
    )
  );

DROP POLICY IF EXISTS tasks_update_assignee_or_manager ON public.tasks;
CREATE POLICY tasks_update_assignee_or_manager ON public.tasks
  FOR UPDATE
  USING (
    assignee_id = auth.uid()
    OR EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = tasks.team_id
        AND tm.user_id = auth.uid()
        AND (tm.can_manage_tasks = true OR tm.role = 'owner')
    )
  )
  WITH CHECK (
    assignee_id = auth.uid()
    OR EXISTS (
      SELECT 1
      FROM public.team_members tm
      WHERE tm.team_id = tasks.team_id
        AND tm.user_id = auth.uid()
        AND (tm.can_manage_tasks = true OR tm.role = 'owner')
    )
  );

-- ──────────────────────────────────────────────────────────────────────────────
-- task_comments
-- ──────────────────────────────────────────────────────────────────────────────
ALTER TABLE IF EXISTS public.task_comments ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS task_comments_select_team ON public.task_comments;
CREATE POLICY task_comments_select_team ON public.task_comments
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.tasks t
      INNER JOIN public.team_members tm ON tm.team_id = t.team_id
      WHERE t.id = task_comments.task_id
        AND tm.user_id = auth.uid()
    )
  );

DROP POLICY IF EXISTS task_comments_insert_team ON public.task_comments;
CREATE POLICY task_comments_insert_team ON public.task_comments
  FOR INSERT WITH CHECK (
    auth.uid() = user_id
    AND EXISTS (
      SELECT 1
      FROM public.tasks t
      INNER JOIN public.team_members tm ON tm.team_id = t.team_id
      WHERE t.id = task_comments.task_id
        AND tm.user_id = auth.uid()
    )
  );

