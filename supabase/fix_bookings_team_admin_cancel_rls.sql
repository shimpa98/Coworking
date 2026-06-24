-- Отмена командной брони владельцем или админом команды (PATCH), даже если user_id брони — другой участник.
-- Примените в SQL Editor Supabase после schema_team_collab / RLS_POLICIES_apply.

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
