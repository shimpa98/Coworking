-- Исправление 403 при создании команды (Supabase SQL Editor).
-- Причина: политика team_members_insert_managers требует уже существующую строку
-- в team_members (is_team_members_manager), а владелец добавляется первым.
-- Также teams_select_member не давал владельцу читать teams до вставки участника.

-- 1) Владелец видит свои команды по owner_id
DROP POLICY IF EXISTS teams_select_owner ON public.teams;
CREATE POLICY teams_select_owner ON public.teams
  FOR SELECT USING (owner_id = auth.uid());

-- 2) Участник видит всех членов команд, в которых он состоит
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

-- 3) Владелец добавляет себя в team_members сразу после создания teams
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
