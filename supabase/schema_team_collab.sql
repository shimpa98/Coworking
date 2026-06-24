-- Командная часть: роли с правами, комментарии к задачам, связь броней с командой.
-- Выполнить в Supabase SQL Editor (один раз).

-- ── 1. Участники: явные права (дополнение к полю role)
ALTER TABLE public.team_members
  ADD COLUMN IF NOT EXISTS can_manage_members boolean NOT NULL DEFAULT false;

ALTER TABLE public.team_members
  ADD COLUMN IF NOT EXISTS can_manage_tasks boolean NOT NULL DEFAULT false;

ALTER TABLE public.team_members
  ADD COLUMN IF NOT EXISTS can_book_for_team boolean NOT NULL DEFAULT false;

-- Нормализовать роль и выставить права по смыслу
UPDATE public.team_members
SET role = lower(trim(role));

UPDATE public.team_members
SET role = 'member'
WHERE role IS NULL OR role NOT IN ('owner', 'admin', 'member');

UPDATE public.team_members
SET
  can_manage_members = true,
  can_manage_tasks = true,
  can_book_for_team = true
WHERE role = 'owner';

UPDATE public.team_members
SET
  can_manage_members = true,
  can_manage_tasks = true,
  can_book_for_team = true
WHERE role = 'admin';

UPDATE public.team_members
SET
  can_manage_members = false,
  can_manage_tasks = false,
  can_book_for_team = false
WHERE role = 'member';

ALTER TABLE public.team_members
  DROP CONSTRAINT IF EXISTS team_members_role_check;

ALTER TABLE public.team_members
  ADD CONSTRAINT team_members_role_check CHECK (role IN ('owner', 'admin', 'member'));

-- Если на team_members включён RLS и PATCH роли из приложения даёт 403, добавьте политику UPDATE
-- для owner / can_manage_members (пример смотри в README или документации Supabase).

-- ── 2. Брони команды (личные брони — team_id NULL)
ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS team_id uuid REFERENCES public.teams (id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS bookings_team_id_starts_idx
  ON public.bookings (team_id, starts_at ASC)
  WHERE team_id IS NOT NULL;

-- Если на bookings включён RLS, добавьте политику чтения «все брони команд, где я участник»,
-- иначе календарь встреч увидит только свои строки. Пример:
--
-- CREATE POLICY "bookings_select_own_or_team"
--   ON public.bookings FOR SELECT
--   USING (
--     auth.uid() = user_id
--     OR (
--       team_id IS NOT NULL
--       AND EXISTS (
--         SELECT 1 FROM public.team_members tm
--         WHERE tm.team_id = bookings.team_id AND tm.user_id = auth.uid()
--       )
--     )
--   );

-- ── 3. Комментарии к задачам
CREATE TABLE IF NOT EXISTS public.task_comments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  task_id uuid NOT NULL REFERENCES public.tasks (id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.users (id) ON DELETE CASCADE,
  body text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS task_comments_task_id_created_idx
  ON public.task_comments (task_id, created_at ASC);

ALTER TABLE public.task_comments ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "task_comments_select_team" ON public.task_comments;
CREATE POLICY "task_comments_select_team" ON public.task_comments
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.tasks t
      INNER JOIN public.team_members tm ON tm.team_id = t.team_id
      WHERE t.id = task_comments.task_id
        AND tm.user_id = auth.uid()
    )
  );

DROP POLICY IF EXISTS "task_comments_insert_team" ON public.task_comments;
CREATE POLICY "task_comments_insert_team" ON public.task_comments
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
